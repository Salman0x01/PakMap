package pk.pakmap.tools.search;

import org.oscim.core.BoundingBox;
import org.oscim.core.GeoPoint;
import org.oscim.core.MercatorProjection;
import org.oscim.core.Tag;
import org.oscim.core.Tile;
import org.oscim.tiling.source.mapfile.MapFile;
import org.oscim.tiling.source.mapfile.MapFileTileSource;
import org.oscim.tiling.source.mapfile.MapReadResult;
import org.oscim.tiling.source.mapfile.PointOfInterest;
import org.oscim.tiling.source.mapfile.Way;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Builds PakMap's offline search database from a mapsforge .map file.
 *
 * Output schema (SQLite, readable by Android 6):
 *   place(id, name, kind, category, area, lat, lon, rank)   kind: city|town|village|suburb|road|poi
 *   place_fts  FTS4(name, category, area)                    docid = place.id
 *   meta(key, value)                                          source map date, build time
 *
 * Usage: BuildSearchIndex <input.map> <output.db> [--places <extra.csv[.gz]>]...
 *
 * --places merges extra POIs (tools/places/fetch_overture_places.py output: Overture Maps
 * shops, restaurants, ...) into the index, skipping those the map already has
 * (see {@link PlaceMerger}). May be given more than once.
 */
public final class BuildSearchIndex {

    /** Blocks of this zoom are read one at a time (≈10 km). */
    private static final byte BLOCK_ZOOM = 12;
    /** Detailed single-tile queries at this zoom include small POIs. */
    private static final byte QUERY_ZOOM = 16;

    private static final Map<String, Integer> PLACE_RANK = Map.of(
        "city", 100, "town", 80, "suburb", 60, "village", 50,
        "neighbourhood", 40, "quarter", 40, "hamlet", 30, "locality", 20);

    private static final Set<String> POI_KEYS = Set.of(
        "amenity", "shop", "tourism", "leisure", "office", "building", "historic",
        "railway", "aeroway", "public_transport", "healthcare", "landuse", "man_made", "sport");

    private static final Set<String> ROAD_TYPES = Set.of(
        "motorway", "motorway_link", "trunk", "trunk_link", "primary", "primary_link",
        "secondary", "secondary_link", "tertiary", "tertiary_link", "unclassified",
        "residential", "living_street", "service", "road");

    private static final String USAGE = "Usage: BuildSearchIndex <input.map> <output.db> [--places <extra.csv[.gz]>]...";
    private static final String PLACES_OPTION = "--places";

    private final List<Entry> entries = new ArrayList<>();
    private final Set<String> seen = new HashSet<>();
    private final List<String> extraSources = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        if (args.length == 4 && args[0].equals("--probe")) {
            probe(new File(args[1]), Double.parseDouble(args[2]), Double.parseDouble(args[3]));
            return;
        }
        if (args.length < 2 || args.length % 2 != 0) usage();
        List<File> places = new ArrayList<>();
        for (int i = 2; i < args.length; i += 2) {
            if (!args[i].equals(PLACES_OPTION)) usage();
            File f = new File(args[i + 1]);
            if (!f.isFile()) {
                System.err.println("No such places file: " + f.getAbsolutePath());
                System.exit(2);
            }
            places.add(f);
        }
        new BuildSearchIndex().run(new File(args[0]), new File(args[1]), places);
    }

    private static void usage() {
        System.err.println(USAGE);
        System.exit(2);
    }

    private void run(File mapFile, File out, List<File> extraPlaces) throws Exception {
        long t0 = System.currentTimeMillis();
        MapFileTileSource source = new MapFileTileSource();
        source.setMapFile(mapFile.getAbsolutePath());
        source.setPreferredLanguage("en");
        var opened = source.open();
        if (!opened.isSuccess()) {
            throw new IllegalStateException("Cannot open " + mapFile.getAbsolutePath() + ": " + opened.getErrorMessage());
        }
        MapFile reader = new MapFile(source);
        BoundingBox bb = source.getMapInfo().boundingBox;

        int x0 = MercatorProjection.longitudeToTileX(bb.getMinLongitude(), BLOCK_ZOOM);
        int x1 = MercatorProjection.longitudeToTileX(bb.getMaxLongitude(), BLOCK_ZOOM);
        int y0 = MercatorProjection.latitudeToTileY(bb.getMaxLatitude(), BLOCK_ZOOM);
        int y1 = MercatorProjection.latitudeToTileY(bb.getMinLatitude(), BLOCK_ZOOM);
        int shift = QUERY_ZOOM - BLOCK_ZOOM;
        long blocks = (long) (x1 - x0 + 1) * (y1 - y0 + 1);
        System.out.printf("Map %s, %d blocks%n", mapFile.getName(), blocks);

        // Multi-tile range queries drop detail in VTM's reader, so: probe each block once,
        // skip empty ones (desert, mountains), and read detailed tiles one by one.
        long done = 0;
        for (int bx = x0; bx <= x1; bx++) {
            for (int by = y0; by <= y1; by++) {
                MapReadResult coarse = reader.readNamedItems(new Tile(bx, by, BLOCK_ZOOM));
                boolean empty = coarse == null || (coarse.pointOfInterests.isEmpty() && coarse.ways.isEmpty());
                if (!empty) {
                    collect(coarse);
                    for (int x = 0; x < (1 << shift); x++) {
                        for (int y = 0; y < (1 << shift); y++) {
                            MapReadResult r = reader.readNamedItems(new Tile((bx << shift) + x, (by << shift) + y, QUERY_ZOOM));
                            if (r != null) collect(r);
                        }
                    }
                }
                if (++done % 2000 == 0) System.out.printf("  %d/%d blocks, %d entries%n", done, blocks, entries.size());
            }
        }
        reader.dispose();
        source.close();
        System.out.printf("Collected %d entries in %ds%n", entries.size(), (System.currentTimeMillis() - t0) / 1000);
        for (File f : extraPlaces) mergePlaces(f);
        write(out, mapFile);
        System.out.printf("Wrote %s (%.1f MB)%n", out, out.length() / 1e6);
    }

    /** Diagnostics: what one block around lat/lon returns at each query zoom. */
    private static void probe(File mapFile, double lat, double lon) {
        MapFileTileSource source = new MapFileTileSource();
        source.setMapFile(mapFile.getAbsolutePath());
        source.open();
        try {
            MapFile reader = new MapFile(source);
            for (byte z = 12; z <= 21; z++) {
                int shift = z - BLOCK_ZOOM;
                int bx = MercatorProjection.longitudeToTileX(lon, BLOCK_ZOOM);
                int by = MercatorProjection.latitudeToTileY(lat, BLOCK_ZOOM);
                Tile ul = new Tile(bx << shift, by << shift, z);
                Tile lr = new Tile(((bx + 1) << shift) - 1, ((by + 1) << shift) - 1, z);
                MapReadResult all = reader.readMapData(ul, lr);
                MapReadResult named = reader.readNamedItems(ul, lr);
                System.out.printf("z%d: all pois=%d ways=%d | named pois=%d ways=%d%n", z,
                    all == null ? -1 : all.pointOfInterests.size(), all == null ? -1 : all.ways.size(),
                    named == null ? -1 : named.pointOfInterests.size(), named == null ? -1 : named.ways.size());
            }
            for (byte z = 13; z <= 16; z++) {
                int shift = z - BLOCK_ZOOM;
                int bx = MercatorProjection.longitudeToTileX(lon, BLOCK_ZOOM) << shift;
                int by = MercatorProjection.latitudeToTileY(lat, BLOCK_ZOOM) << shift;
                Set<String> pois = new HashSet<>();
                Set<String> ways = new HashSet<>();
                Set<String> buildings = new HashSet<>();
                for (int x = 0; x < (1 << shift); x++) {
                    for (int y = 0; y < (1 << shift); y++) {
                        MapReadResult r = reader.readNamedItems(new Tile(bx + x, by + y, z));
                        if (r != null) {
                            for (PointOfInterest p : r.pointOfInterests) pois.add(tag(p.tags, "name") + p.position);
                            for (Way w : r.ways) ways.add(tag(w.tags, "name") + w.geoPoints[0][0]);
                        }
                        MapReadResult all = reader.readMapData(new Tile(bx + x, by + y, z));
                        if (all != null) {
                            for (Way w : all.ways) {
                                for (org.oscim.core.Tag t : w.tags) {
                                    if (t.key.equals("building")) { buildings.add(String.valueOf(w.geoPoints[0][0])); break; }
                                }
                            }
                        }
                    }
                }
                System.out.printf("single tiles z%d: unique named pois=%d ways=%d buildings=%d%n", z, pois.size(), ways.size(), buildings.size());
            }
            reader.dispose();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void collect(MapReadResult r) {
        if (r.pointOfInterests != null) {
            for (PointOfInterest p : r.pointOfInterests) {
                String name = tag(p.tags, "name");
                if (name == null) continue;
                String place = tag(p.tags, "place");
                if (place != null && PLACE_RANK.containsKey(place)) {
                    add(name, place, place, p.position.getLatitude(), p.position.getLongitude(), PLACE_RANK.get(place));
                } else {
                    String cat = category(p.tags);
                    if (cat != null) add(name, Entry.KIND_POI, cat, p.position.getLatitude(), p.position.getLongitude(), 10);
                }
            }
        }
        if (r.ways != null) {
            for (Way w : r.ways) {
                String name = tag(w.tags, "name");
                if (name == null || w.geoPoints.length == 0 || w.geoPoints[0].length == 0) continue;
                GeoPoint at = w.labelPosition != null ? w.labelPosition : middle(w.geoPoints[0]);
                String highway = tag(w.tags, "highway");
                if (highway != null && ROAD_TYPES.contains(highway)) {
                    add(name, "road", highway, at.getLatitude(), at.getLongitude(), roadRank(highway));
                } else {
                    String cat = category(w.tags);
                    if (cat != null) add(name, Entry.KIND_POI, cat, at.getLatitude(), at.getLongitude(), 10);
                }
            }
        }
    }

    private void mergePlaces(File file) throws Exception {
        List<Entry> extra = PlaceCsv.read(file);
        PlaceMerger.Stats s = PlaceMerger.merge(entries, extra);
        extraSources.add(file.getName() + " " + s.added());
        System.out.printf("%s: %d places, %d added, %d already in the map, %d map POIs got a better category%n",
            file.getName(), extra.size(), s.added(), s.duplicates(), s.upgraded());
    }

    private void add(String name, String kind, String category, double lat, double lon, int rank) {
        name = clean(name);
        if (name.isEmpty()) return;
        // De-duplicate: same name & kind within ~1–2 km (roads are split into many ways).
        String key = name.toLowerCase(Locale.ROOT) + '|' + kind + '|'
            + Math.round(lat * 50) + '|' + Math.round(lon * 50);
        if (!seen.add(key)) return;
        entries.add(new Entry(name, kind, category, lat, lon, rank));
    }

    private void write(File out, File mapFile) throws Exception {
        out.getParentFile().mkdirs();
        if (out.exists() && !out.delete()) throw new IllegalStateException("Cannot replace " + out);
        File tmp = new File(out.getPath() + ".tmp");
        tmp.delete();

        AreaIndex areas = new AreaIndex(entries);
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + tmp.getAbsolutePath())) {
            c.setAutoCommit(false);
            try (Statement s = c.createStatement()) {
                s.execute("PRAGMA page_size=4096");
                s.execute("CREATE TABLE place (id INTEGER PRIMARY KEY, name TEXT NOT NULL, kind TEXT NOT NULL, "
                    + "category TEXT, area TEXT, lat REAL NOT NULL, lon REAL NOT NULL, rank INTEGER NOT NULL)");
                // Default 'simple' tokenizer: available on every Android SQLite build.
                s.execute("CREATE VIRTUAL TABLE place_fts USING fts4(name, category, area)");
                s.execute("CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT)");
            }
            try (PreparedStatement p = c.prepareStatement("INSERT INTO place VALUES (?,?,?,?,?,?,?,?)");
                 PreparedStatement f = c.prepareStatement("INSERT INTO place_fts (docid, name, category, area) VALUES (?,?,?,?)")) {
                long id = 0;
                for (Entry e : entries) {
                    id++;
                    String area = e.kind().equals("city") ? null : areas.nearestTown(e.lat(), e.lon());
                    if (area == null) area = e.area();
                    p.setLong(1, id);
                    p.setString(2, e.name());
                    p.setString(3, e.kind());
                    p.setString(4, e.category());
                    p.setString(5, area);
                    p.setDouble(6, round6(e.lat()));
                    p.setDouble(7, round6(e.lon()));
                    p.setInt(8, e.rank());
                    p.addBatch();
                    f.setLong(1, id);
                    f.setString(2, e.name());
                    f.setString(3, e.ftsCategory());
                    f.setString(4, area);
                    f.addBatch();
                    if (id % 5000 == 0) { p.executeBatch(); f.executeBatch(); }
                }
                p.executeBatch();
                f.executeBatch();
            }
            try (PreparedStatement m = c.prepareStatement("INSERT INTO meta VALUES (?,?)")) {
                m.setString(1, "source_map"); m.setString(2, mapFile.getName() + " " + mapFile.lastModified()); m.executeUpdate();
                m.setString(1, "built_at"); m.setString(2, Long.toString(System.currentTimeMillis())); m.executeUpdate();
                m.setString(1, "schema"); m.setString(2, "1"); m.executeUpdate();
                if (!extraSources.isEmpty()) {
                    m.setString(1, "extra_places"); m.setString(2, String.join(", ", extraSources)); m.executeUpdate();
                }
            }
            try (Statement s = c.createStatement()) {
                s.execute("INSERT INTO place_fts(place_fts) VALUES('optimize')");
                // "Nearest fuel / hotels / ..." lookups: category + latitude band.
                s.execute("CREATE INDEX idx_place_category ON place(category, lat)");
            }
            c.commit();
            c.setAutoCommit(true); // VACUUM cannot run inside a transaction
            try (Statement s = c.createStatement()) { s.execute("VACUUM"); }
        }
        if (!tmp.renameTo(out)) throw new IllegalStateException("Cannot move " + tmp + " to " + out);
    }

    private static int roadRank(String highway) {
        return switch (highway) {
            case "motorway", "trunk" -> 45;
            case "primary", "secondary" -> 35;
            case "tertiary" -> 25;
            default -> 15;
        };
    }

    private static String category(List<Tag> tags) {
        for (Tag t : tags) {
            if (POI_KEYS.contains(t.key) && t.value != null && !t.value.equals("yes")) return t.value;
        }
        for (Tag t : tags) if (POI_KEYS.contains(t.key)) return t.key;
        return null;
    }

    private static String tag(List<Tag> tags, String key) {
        for (Tag t : tags) if (key.equals(t.key)) return t.value;
        return null;
    }

    private static GeoPoint middle(GeoPoint[] pts) {
        return pts[pts.length / 2];
    }

    private static String clean(String s) {
        return s.replace('\n', ' ').replace('\r', ' ').trim();
    }

    private static double round6(double v) {
        return Math.round(v * 1e6) / 1e6;
    }

    /** Grid lookup of the nearest city/town/village name, for "Mall Road, Lahore" style labels. */
    private static final class AreaIndex {
        private static final double CELL = 0.25; // degrees
        private final Map<Long, List<Entry>> grid = new HashMap<>();

        AreaIndex(List<Entry> all) {
            for (Entry e : all) {
                if (e.kind().equals("city") || e.kind().equals("town") || e.kind().equals("village")) {
                    grid.computeIfAbsent(cell(e.lat(), e.lon()), k -> new ArrayList<>()).add(e);
                }
            }
        }

        String nearestTown(double lat, double lon) {
            Entry best = null;
            double bestScore = Double.MAX_VALUE;
            long cx = (long) Math.floor(lon / CELL);
            long cy = (long) Math.floor(lat / CELL);
            for (long dx = -1; dx <= 1; dx++) {
                for (long dy = -1; dy <= 1; dy++) {
                    List<Entry> list = grid.get(((cx + dx) << 32) ^ (cy + dy));
                    if (list == null) continue;
                    for (Entry e : list) {
                        double d = Math.hypot((e.lat() - lat), (e.lon() - lon) * Math.cos(Math.toRadians(lat)));
                        // Cities "reach" further than villages.
                        double reach = e.kind().equals("city") ? 0.25 : e.kind().equals("town") ? 0.08 : 0.03;
                        if (d > reach) continue;
                        double score = d / reach;
                        if (score < bestScore) { bestScore = score; best = e; }
                    }
                }
            }
            return best == null ? null : best.name();
        }

        private static long cell(double lat, double lon) {
            return ((long) Math.floor(lon / CELL) << 32) ^ (long) Math.floor(lat / CELL);
        }
    }
}
