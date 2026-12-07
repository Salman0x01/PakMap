package pk.pakmap.tools.buildings;

import crosby.binary.file.BlockOutputStream;
import crosby.binary.osmosis.OsmosisSerializer;
import org.openstreetmap.osmosis.core.Osmosis;
import org.openstreetmap.osmosis.core.container.v0_6.BoundContainer;
import org.openstreetmap.osmosis.core.container.v0_6.NodeContainer;
import org.openstreetmap.osmosis.core.container.v0_6.WayContainer;
import org.openstreetmap.osmosis.core.domain.v0_6.Bound;
import org.openstreetmap.osmosis.core.domain.v0_6.CommonEntityData;
import org.openstreetmap.osmosis.core.domain.v0_6.Node;
import org.openstreetmap.osmosis.core.domain.v0_6.OsmUser;
import org.openstreetmap.osmosis.core.domain.v0_6.Tag;
import org.openstreetmap.osmosis.core.domain.v0_6.Way;
import org.openstreetmap.osmosis.core.domain.v0_6.WayNode;
import org.oscim.core.BoundingBox;
import org.oscim.core.GeoPoint;
import org.oscim.core.MercatorProjection;
import org.oscim.core.Tile;
import org.oscim.tiling.source.mapfile.MapFile;
import org.oscim.tiling.source.mapfile.MapFileTileSource;
import org.oscim.tiling.source.mapfile.MapReadResult;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Builds pakistan-buildings.map: an overlay map (drawn on top of the base pakistan.map) with
 * the building footprints OpenStreetMap does not have yet, from Microsoft's Global ML Building
 * Footprints (ODbL, https://github.com/microsoft/GlobalMLBuildingFootprints).
 *
 * Steps:
 *  1. Read existing OSM buildings and roads from the base map into spatial grids.
 *  2. Stream every footprint tile (gzipped GeoJSON lines); keep plausible footprints that do
 *     not overlap an OSM building and do not sit on a road. Pass 1 writes nodes, pass 2 writes ways (PBF needs nodes first).
 *  3. Run the mapsforge map writer (Osmosis plugin) on that PBF.
 *
 * Usage: BuildBuildingsMap --base pakistan.map --footprints dir --out pakistan-buildings.map
 *                          [--work dir] [--threads 8] [--limit-files N]
 */
public final class BuildBuildingsMap {

    // Footprint sanity limits (m²): drop ML noise and giant false positives.
    private static final double MIN_AREA_M2 = 15;
    private static final double MAX_AREA_M2 = 40_000;
    /** A footprint overlapping an OSM building by this much of its own box is a duplicate. */
    private static final double DUPLICATE_OVERLAP = 0.3;
    private static final double GRID_DEG = 0.002; // ~200 m cells
    private static final long ID_BASE = 200_000_000_000L; // far above real OSM ids

    private final Map<Long, float[]> osmGrid = new HashMap<>(); // cell -> packed bboxes
    private final Map<Long, Integer> osmGridCount = new HashMap<>();
    private BoundingBox area;

    public static void main(String[] args) throws Exception {
        Map<String, String> a = parseArgs(args);
        new BuildBuildingsMap().run(
            new File(a.get("--base")), new File(a.get("--footprints")), new File(a.get("--out")),
            new File(a.getOrDefault("--work", new File(a.get("--out")).getParent() + "/work")),
            Integer.parseInt(a.getOrDefault("--threads", "8")),
            Integer.parseInt(a.getOrDefault("--limit-files", "0")));
        // The map writer leaves non-daemon worker threads behind; the file is complete here.
        System.exit(0);
    }

    private void run(File baseMap, File footprintDir, File out, File work, int threads, int limitFiles) throws Exception {
        long t0 = System.currentTimeMillis();
        work.mkdirs();
        out.getAbsoluteFile().getParentFile().mkdirs();

        loadOsmBuildings(baseMap);
        log("OSM buildings indexed (%d grid cells) in %ds", osmGrid.size(), secs(t0));

        File[] files = footprintDir.listFiles((d, n) -> n.endsWith(".csv.gz"));
        if (files == null || files.length == 0) throw new IllegalStateException("No footprint files in " + footprintDir);
        Arrays.sort(files);
        if (limitFiles > 0) files = Arrays.copyOf(files, Math.min(limitFiles, files.length));

        File pbf = new File(work, "pakistan-buildings.osm.pbf");
        writePbf(files, pbf);
        log("PBF written (%,d MB) after %ds", pbf.length() >> 20, secs(t0));

        writeMap(pbf, out, threads);
        log("Done: %s (%,d MB) in %d min", out, out.length() >> 20, secs(t0) / 60);
    }

    // --- 1. Existing OSM buildings --------------------------------------------------

    private void loadOsmBuildings(File baseMap) throws IOException {
        MapFileTileSource src = new MapFileTileSource();
        src.setMapFile(baseMap.getAbsolutePath());
        if (!src.open().isSuccess()) throw new IllegalStateException("Cannot open " + baseMap);
        area = src.getMapInfo().boundingBox;
        MapFile reader = new MapFile(src);
        byte blockZoom = 12;
        byte tileZoom = 16;
        int shift = tileZoom - blockZoom;
        int x0 = MercatorProjection.longitudeToTileX(area.getMinLongitude(), blockZoom);
        int x1 = MercatorProjection.longitudeToTileX(area.getMaxLongitude(), blockZoom);
        int y0 = MercatorProjection.latitudeToTileY(area.getMaxLatitude(), blockZoom);
        int y1 = MercatorProjection.latitudeToTileY(area.getMinLatitude(), blockZoom);
        long count = 0;
        for (int bx = x0; bx <= x1; bx++) {
            for (int by = y0; by <= y1; by++) {
                MapReadResult coarse = reader.readMapData(new Tile(bx, by, blockZoom));
                if (coarse == null || coarse.ways.isEmpty()) continue;
                for (int x = 0; x < (1 << shift); x++) {
                    for (int y = 0; y < (1 << shift); y++) {
                        MapReadResult r = reader.readMapData(new Tile((bx << shift) + x, (by << shift) + y, tileZoom));
                        if (r == null) continue;
                        for (org.oscim.tiling.source.mapfile.Way w : r.ways) {
                            if (w.geoPoints.length == 0) continue;
                            if (isOpenArea(w)) {
                                for (GeoPoint[] part : w.geoPoints) addOpenArea(part);
                            } else if (isBuilding(w)) {
                                addOsmBox(bbox(w.geoPoints[0]));
                                count++;
                            } else {
                                double halfWidth = roadHalfWidthM(w);
                                if (halfWidth > 0) for (GeoPoint[] part : w.geoPoints) addRoad(part, halfWidth);
                            }
                        }
                    }
                }
            }
        }
        reader.dispose();
        src.close();
        log("OSM building outlines read: %,d (tiles overlap, so some counted twice); road cells: %,d", count, roadGrid.size());
    }

    // --- Roads: footprints must not sit on a road -------------------------------------

    private final Map<Long, float[]> roadGrid = new HashMap<>(); // cell -> packed [lat1,lon1,lat2,lon2,halfW]
    private final Map<Long, Integer> roadGridCount = new HashMap<>();
    private static final double ROAD_PIECE_M = 80; // split long segments so a ±1 cell search finds them

    /**
     * Half the real carriageway width (m), 0 if not a road. A footprint is dropped only if it
     * covers the carriageway itself: in Pakistani bazaars shops stand right at the road edge,
     * and a wider buffer (the drawn road width) removed the whole front row of buildings.
     */
    private static double roadHalfWidthM(org.oscim.tiling.source.mapfile.Way w) {
        for (org.oscim.core.Tag t : w.tags) {
            if (!"highway".equals(t.key) || t.value == null) continue;
            switch (t.value) {
                case "motorway": return 7;
                case "trunk": return 5.5;
                case "primary": return 4.5;
                case "secondary": return 4;
                case "motorway_link": case "trunk_link": case "primary_link":
                case "secondary_link": case "tertiary": case "tertiary_link": return 3.5;
                case "residential": case "unclassified": case "living_street": case "road": return 2.5;
                case "service": return 1.5;
                default: return 0;
            }
        }
        return 0;
    }

    private void addRoad(GeoPoint[] pts, double halfWidth) {
        for (int i = 0; i + 1 < pts.length; i++) {
            double lat1 = pts[i].getLatitude(), lon1 = pts[i].getLongitude();
            double lat2 = pts[i + 1].getLatitude(), lon2 = pts[i + 1].getLongitude();
            double len = distM(lat1, lon1, lat2, lon2);
            int pieces = Math.max(1, (int) Math.ceil(len / ROAD_PIECE_M));
            for (int p = 0; p < pieces; p++) {
                double a = (double) p / pieces, b = (double) (p + 1) / pieces;
                float[] seg = {
                    (float) (lat1 + (lat2 - lat1) * a), (float) (lon1 + (lon2 - lon1) * a),
                    (float) (lat1 + (lat2 - lat1) * b), (float) (lon1 + (lon2 - lon1) * b),
                    (float) halfWidth};
                long c = cell(0.5 * (seg[0] + seg[2]), 0.5 * (seg[1] + seg[3]));
                int n = roadGridCount.getOrDefault(c, 0);
                float[] arr = roadGrid.get(c);
                if (arr == null) arr = new float[20];
                if ((n + 1) * 5 > arr.length) arr = Arrays.copyOf(arr, arr.length * 2);
                System.arraycopy(seg, 0, arr, n * 5, 5);
                roadGrid.put(c, arr);
                roadGridCount.put(c, n + 1);
            }
        }
    }

    /** True if the footprint polygon comes within a road's half-width (i.e. would sit on the road). */
    private boolean onRoad(double[] ring, double[] box) {
        double lat0 = 0.5 * (box[0] + box[2]), lon0 = 0.5 * (box[1] + box[3]);
        double kx = 111_320.0 * Math.cos(Math.toRadians(lat0)), ky = 110_574.0;
        int n = ring.length / 2;
        double[] px = new double[n], py = new double[n];
        for (int i = 0; i < n; i++) { px[i] = (ring[i * 2] - lon0) * kx; py[i] = (ring[i * 2 + 1] - lat0) * ky; }
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                long c = cell(lat0 + dy * GRID_DEG, lon0 + dx * GRID_DEG);
                float[] arr = roadGrid.get(c);
                if (arr == null) continue;
                int count = roadGridCount.get(c);
                for (int s = 0; s < count; s++) {
                    double ax = (arr[s * 5 + 1] - lon0) * kx, ay = (arr[s * 5] - lat0) * ky;
                    double bx = (arr[s * 5 + 3] - lon0) * kx, by = (arr[s * 5 + 2] - lat0) * ky;
                    double half = arr[s * 5 + 4];
                    if (pointInPolygon(ax, ay, px, py) || pointInPolygon(bx, by, px, py)) return true;
                    for (int i = 0; i + 1 < n; i++) {
                        if (segSegDist(ax, ay, bx, by, px[i], py[i], px[i + 1], py[i + 1]) < half) return true;
                    }
                }
            }
        }
        return false;
    }

    static boolean pointInPolygon(double x, double y, double[] px, double[] py) {
        boolean in = false;
        for (int i = 0, j = px.length - 1; i < px.length; j = i++) {
            if ((py[i] > y) != (py[j] > y) && x < (px[j] - px[i]) * (y - py[i]) / (py[j] - py[i]) + px[i]) in = !in;
        }
        return in;
    }

    /** Minimum distance between segments AB and CD (0 if they cross). */
    static double segSegDist(double ax, double ay, double bx, double by, double cx, double cy, double dx, double dy) {
        if (cross(ax, ay, bx, by, cx, cy) * cross(ax, ay, bx, by, dx, dy) < 0
            && cross(cx, cy, dx, dy, ax, ay) * cross(cx, cy, dx, dy, bx, by) < 0) return 0;
        return Math.min(Math.min(ptSeg(ax, ay, cx, cy, dx, dy), ptSeg(bx, by, cx, cy, dx, dy)),
            Math.min(ptSeg(cx, cy, ax, ay, bx, by), ptSeg(dx, dy, ax, ay, bx, by)));
    }

    private static double cross(double ax, double ay, double bx, double by, double px, double py) {
        return (bx - ax) * (py - ay) - (by - ay) * (px - ax);
    }

    private static double ptSeg(double px, double py, double ax, double ay, double bx, double by) {
        double dx = bx - ax, dy = by - ay, len2 = dx * dx + dy * dy;
        double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / len2));
        return Math.hypot(ax + t * dx - px, ay + t * dy - py);
    }

    private static double distM(double lat1, double lon1, double lat2, double lon2) {
        double kx = 111_320.0 * Math.cos(Math.toRadians(lat1));
        return Math.hypot((lon2 - lon1) * kx, (lat2 - lat1) * 110_574.0);
    }

    // --- Open areas: fuel station forecourts and car parks have no buildings ------------

    /** cell -> list of polygons [lon0,lat0,lon1,lat1,...] touching that cell. */
    private final Map<Long, List<double[]>> openAreas = new HashMap<>();

    /**
     * OSM fuel stations and car parks. ML footprints there are canopies, sheds and parked
     * buses read as roofs; drawing them as 8 m blocks hid the forecourt the car stands in.
     */
    private static boolean isOpenArea(org.oscim.tiling.source.mapfile.Way w) {
        for (org.oscim.core.Tag t : w.tags) {
            if ("amenity".equals(t.key) && ("fuel".equals(t.value) || "parking".equals(t.value))) return true;
        }
        return false;
    }

    private void addOpenArea(GeoPoint[] pts) {
        if (pts.length < 4) return;
        double[] poly = new double[pts.length * 2];
        double minLat = 90, minLon = 180, maxLat = -90, maxLon = -180;
        for (int i = 0; i < pts.length; i++) {
            poly[i * 2] = pts[i].getLongitude();
            poly[i * 2 + 1] = pts[i].getLatitude();
            minLat = Math.min(minLat, pts[i].getLatitude());
            maxLat = Math.max(maxLat, pts[i].getLatitude());
            minLon = Math.min(minLon, pts[i].getLongitude());
            maxLon = Math.max(maxLon, pts[i].getLongitude());
        }
        if ((maxLat - minLat) > 20 * GRID_DEG || (maxLon - minLon) > 20 * GRID_DEG) return; // bogus giant area
        for (double la = Math.floor(minLat / GRID_DEG) * GRID_DEG; la <= maxLat; la += GRID_DEG) {
            for (double lo = Math.floor(minLon / GRID_DEG) * GRID_DEG; lo <= maxLon; lo += GRID_DEG) {
                openAreas.computeIfAbsent(cell(la + GRID_DEG / 2, lo + GRID_DEG / 2), k -> new ArrayList<>()).add(poly);
            }
        }
    }

    /** True if the footprint's centre lies in a fuel station / car park. */
    private boolean inOpenArea(double[] box) {
        double lat = 0.5 * (box[0] + box[2]), lon = 0.5 * (box[1] + box[3]);
        List<double[]> polys = openAreas.get(cell(lat, lon));
        if (polys == null) return false;
        for (double[] poly : polys) {
            int n = poly.length / 2;
            double[] px = new double[n], py = new double[n];
            for (int i = 0; i < n; i++) { px[i] = poly[i * 2]; py[i] = poly[i * 2 + 1]; }
            if (pointInPolygon(lon, lat, px, py)) return true;
        }
        return false;
    }

    private static boolean isBuilding(org.oscim.tiling.source.mapfile.Way w) {
        for (org.oscim.core.Tag t : w.tags) if ("building".equals(t.key)) return true;
        return false;
    }

    private static float[] bbox(GeoPoint[] pts) {
        float minLat = Float.MAX_VALUE, minLon = Float.MAX_VALUE, maxLat = -Float.MAX_VALUE, maxLon = -Float.MAX_VALUE;
        for (GeoPoint p : pts) {
            minLat = Math.min(minLat, (float) p.getLatitude());
            maxLat = Math.max(maxLat, (float) p.getLatitude());
            minLon = Math.min(minLon, (float) p.getLongitude());
            maxLon = Math.max(maxLon, (float) p.getLongitude());
        }
        return new float[]{minLat, minLon, maxLat, maxLon};
    }

    private void addOsmBox(float[] b) {
        long cell = cell(0.5 * (b[0] + b[2]), 0.5 * (b[1] + b[3]));
        int n = osmGridCount.getOrDefault(cell, 0);
        float[] arr = osmGrid.get(cell);
        if (arr == null) arr = new float[16];
        if ((n + 1) * 4 > arr.length) arr = Arrays.copyOf(arr, arr.length * 2);
        System.arraycopy(b, 0, arr, n * 4, 4);
        osmGrid.put(cell, arr);
        osmGridCount.put(cell, n + 1);
    }

    private static long cell(double lat, double lon) {
        return ((long) Math.floor(lat / GRID_DEG) << 32) ^ (Math.floorMod((long) Math.floor(lon / GRID_DEG), 1L << 32));
    }

    /** True if the footprint box overlaps an OSM building box enough to be a duplicate. */
    private boolean overlapsOsm(double minLat, double minLon, double maxLat, double maxLon) {
        double ownArea = (maxLat - minLat) * (maxLon - minLon);
        if (ownArea <= 0) return true;
        double cLat = 0.5 * (minLat + maxLat), cLon = 0.5 * (minLon + maxLon);
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                long c = cell(cLat + dy * GRID_DEG, cLon + dx * GRID_DEG);
                float[] arr = osmGrid.get(c);
                if (arr == null) continue;
                int n = osmGridCount.get(c);
                for (int i = 0; i < n; i++) {
                    double iy = Math.min(maxLat, arr[i * 4 + 2]) - Math.max(minLat, arr[i * 4]);
                    double ix = Math.min(maxLon, arr[i * 4 + 3]) - Math.max(minLon, arr[i * 4 + 1]);
                    if (iy > 0 && ix > 0 && iy * ix >= DUPLICATE_OVERLAP * ownArea) return true;
                }
            }
        }
        return false;
    }

    // --- 2. Footprints -> PBF ------------------------------------------------------

    private void writePbf(File[] files, File pbf) throws IOException {
        Files.deleteIfExists(pbf.toPath());
        BitSet keep = new BitSet();
        OsmosisSerializer sink = new OsmosisSerializer(new BlockOutputStream(new FileOutputStream(pbf)));
        sink.setUseDense(true);
        sink.initialize(Collections.emptyMap());
        sink.process(new BoundContainer(new Bound(area.getMaxLongitude(), area.getMinLongitude(),
            area.getMaxLatitude(), area.getMinLatitude(), "PakMap building footprints (Overture Maps / Microsoft ML)")));
        Date now = new Date();

        // Pass 1: decide which footprints to keep, write their nodes.
        long index = 0, kept = 0, nodeId = ID_BASE, tooSmall = 0, tooBig = 0, dup = 0, outside = 0, onRoad = 0, openArea = 0;
        for (File f : files) {
            try (BufferedReader r = reader(f)) {
                String line;
                while ((line = r.readLine()) != null) {
                    double[] ring = parseRing(line);
                    long i = index++;
                    if (ring == null) continue;
                    double[] box = ringBox(ring);
                    if (!area.contains(new GeoPoint(0.5 * (box[0] + box[2]), 0.5 * (box[1] + box[3])))) { outside++; continue; }
                    double a = areaM2(ring);
                    if (a < MIN_AREA_M2) { tooSmall++; continue; }
                    if (a > MAX_AREA_M2) { tooBig++; continue; }
                    if (overlapsOsm(box[0], box[1], box[2], box[3])) { dup++; continue; }
                    if (onRoad(ring, box)) { onRoad++; continue; }
                    if (inOpenArea(box)) { openArea++; continue; }
                    keep.set((int) i);
                    kept++;
                    for (int p = 0; p < ring.length / 2 - 1; p++) { // last point repeats the first
                        sink.process(new NodeContainer(new Node(nodeId++, 1, now, OsmUser.NONE, 0, ring[p * 2 + 1], ring[p * 2])));
                    }
                }
            }
            log("  pass 1 %s: %,d read, %,d kept", f.getName(), index, kept);
        }
        log("Footprints: %,d read, %,d kept, %,d duplicates of OSM, %,d on roads, %,d in fuel stations/car parks, %,d tiny, %,d huge, %,d outside",
            index, kept, dup, onRoad, openArea, tooSmall, tooBig, outside);

        // Pass 2: ways, in the same order, referencing the same node ids.
        index = 0;
        long wayId = ID_BASE;
        nodeId = ID_BASE;
        List<Tag> plain = Collections.singletonList(new Tag("building", "yes"));
        for (File f : files) {
            try (BufferedReader r = reader(f)) {
                String line;
                while ((line = r.readLine()) != null) {
                    long i = index++;
                    if (!keep.get((int) i)) continue;
                    double[] ring = parseRing(line);
                    int n = ring.length / 2 - 1;
                    List<WayNode> refs = new ArrayList<>(n + 1);
                    for (int p = 0; p < n; p++) refs.add(new WayNode(nodeId + p));
                    refs.add(new WayNode(nodeId)); // closed
                    nodeId += n;
                    double h = parseHeight(line);
                    List<Tag> tags = h > 0
                        ? Arrays.asList(new Tag("building", "yes"), new Tag("height", String.format(Locale.US, "%.1f", h)))
                        : plain;
                    Way way = new Way(new CommonEntityData(wayId++, 1, now, OsmUser.NONE, 0, tags));
                    way.getWayNodes().addAll(refs);
                    sink.process(new WayContainer(way));
                }
            }
        }
        sink.complete();
        sink.close();
    }

    private static BufferedReader reader(File f) throws IOException {
        InputStream in = new GZIPInputStream(new FileInputStream(f), 1 << 16);
        return new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16);
    }

    /**
     * Outer ring of a GeoJSON polygon line as [lon0, lat0, lon1, lat1, ...] (closed),
     * parsed by hand (fast, no JSON library). Null if malformed.
     */
    static double[] parseRing(String line) {
        int c = line.indexOf("\"coordinates\"");
        if (c < 0) return null;
        int start = line.indexOf("[[[", c);
        if (start < 0) return null;
        int end = line.indexOf("]]", start);
        if (end < 0) return null;
        String body = line.substring(start + 3, end); // "lon,lat],[lon,lat],..."
        String[] parts = body.split("\\],\\s*\\[");
        if (parts.length < 4) return null;
        double[] out = new double[parts.length * 2];
        for (int i = 0; i < parts.length; i++) {
            String[] xy = parts[i].replace("[", "").replace("]", "").split(",");
            if (xy.length < 2) return null;
            out[i * 2] = Double.parseDouble(xy[0].trim());
            out[i * 2 + 1] = Double.parseDouble(xy[1].trim());
        }
        return out;
    }

    /** "height" property in metres (Overture / Microsoft), or -1 when unknown. */
    static double parseHeight(String line) {
        int k = line.indexOf("\"height\"");
        if (k < 0) return -1;
        int start = line.indexOf(':', k) + 1;
        while (start < line.length() && line.charAt(start) == ' ') start++;
        int end = start;
        while (end < line.length() && "-+0123456789.eE".indexOf(line.charAt(end)) >= 0) end++;
        try {
            return Double.parseDouble(line.substring(start, end));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static double[] ringBox(double[] ring) {
        double minLat = 90, minLon = 180, maxLat = -90, maxLon = -180;
        for (int i = 0; i < ring.length; i += 2) {
            minLon = Math.min(minLon, ring[i]);
            maxLon = Math.max(maxLon, ring[i]);
            minLat = Math.min(minLat, ring[i + 1]);
            maxLat = Math.max(maxLat, ring[i + 1]);
        }
        return new double[]{minLat, minLon, maxLat, maxLon};
    }

    /** Polygon area in m² (shoelace on a local flat projection). */
    static double areaM2(double[] ring) {
        double lat0 = ring[1];
        double kx = 111_320.0 * Math.cos(Math.toRadians(lat0)), ky = 110_574.0;
        double s = 0;
        for (int i = 0; i + 3 < ring.length; i += 2) {
            double x1 = ring[i] * kx, y1 = ring[i + 1] * ky, x2 = ring[i + 2] * kx, y2 = ring[i + 3] * ky;
            s += x1 * y2 - x2 * y1;
        }
        return Math.abs(s) / 2;
    }

    // --- 3. PBF -> .map --------------------------------------------------------------

    private void writeMap(File pbf, File out, int threads) throws IOException {
        File tagMapping = new File(pbf.getParentFile(), "buildings-tag-mapping.xml");
        try (InputStream in = BuildBuildingsMap.class.getResourceAsStream("/buildings-tag-mapping.xml")) {
            Files.copy(in, tagMapping.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        String bbox = String.format(Locale.US, "%.6f,%.6f,%.6f,%.6f",
            area.getMinLatitude(), area.getMinLongitude(), area.getMaxLatitude(), area.getMaxLongitude());
        Files.deleteIfExists(out.toPath());
        Osmosis.run(new String[]{
            "-q",
            // The mapsforge writer registers itself via its jar's osmosis-plugins.conf.
            "--read-pbf", "file=" + pbf.getAbsolutePath(),
            "--mapfile-writer",
            "file=" + out.getAbsolutePath(),
            "type=hd",
            "bbox=" + bbox,
            "zoom-interval-conf=15,14,21",
            "tag-conf-file=" + tagMapping.getAbsolutePath(),
            "label-position=false",
            "polylabel=false",
            "threads=" + threads,
            "comment=PakMap building overlay: Microsoft Global ML Building Footprints (ODbL)",
        });
        if (!out.isFile() || out.length() == 0) throw new IllegalStateException("Map writer produced no file");
    }

    // --- helpers ---------------------------------------------------------------------

    private static Map<String, String> parseArgs(String[] args) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i + 1 < args.length; i += 2) m.put(args[i], args[i + 1]);
        for (String req : new String[]{"--base", "--footprints", "--out"}) {
            if (!m.containsKey(req)) throw new IllegalArgumentException("Missing " + req);
        }
        return m;
    }

    private static long secs(long t0) {
        return (System.currentTimeMillis() - t0) / 1000;
    }

    private static void log(String fmt, Object... args) {
        System.out.printf(Locale.US, fmt + "%n", args);
    }
}
