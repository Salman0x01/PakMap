package pk.pakmap.tools.search;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Merges places from another source (Overture) into the map-derived entries, keeping one of
 * each real place: an extra place whose name is similar ({@link NameMatcher}) to a POI within
 * {@link #DUPLICATE_RADIUS_M} is dropped. The map's own POI wins, except that a map POI with
 * only a generic category (a named building, "retail" area, ...) takes over the extra place's
 * more useful category, so it shows up under e.g. Food or Shops. Extra places are also
 * de-duplicated among themselves, the more confident one kept.
 */
final class PlaceMerger {

    static final double DUPLICATE_RADIUS_M = 100;

    /** Map categories that say little about what the place is; a duplicate may replace them. */
    static final Set<String> GENERIC_CATEGORIES = Set.of(
        "building", "house", "yes", "commercial", "retail", "residential", "apartments",
        "office", "industrial", "construction", "roof");

    private static final double METRES_PER_DEGREE = 111_320;
    /** Grid cell edge (degrees of latitude); a cell is about 220 m. */
    private static final double CELL_DEG = 0.002;

    record Stats(int added, int duplicates, int upgraded) {}

    private PlaceMerger() {}

    /** Adds the non-duplicate [extra] places to [entries] (in place) and reports what happened. */
    static Stats merge(List<Entry> entries, List<Entry> extra) {
        Grid grid = new Grid(entries);
        for (int i = 0; i < entries.size(); i++) {
            if (Entry.KIND_POI.equals(entries.get(i).kind())) grid.add(i);
        }
        List<Entry> byConfidence = new ArrayList<>(extra);
        byConfidence.sort(Comparator.comparingInt(Entry::rank).reversed());

        int added = 0, duplicates = 0, upgraded = 0;
        for (Entry x : byConfidence) {
            int dup = grid.findDuplicate(x);
            if (dup < 0) {
                entries.add(x);
                grid.add(entries.size() - 1);
                added++;
                continue;
            }
            Entry existing = entries.get(dup);
            if (isGeneric(existing.category()) && !isGeneric(x.category())) {
                entries.set(dup, existing.withCategory(x.category(), x.keywords()));
                upgraded++;
            } else {
                duplicates++;
            }
        }
        return new Stats(added, duplicates, upgraded);
    }

    static boolean isGeneric(String category) {
        return category == null || GENERIC_CATEGORIES.contains(category);
    }

    static double distanceMetres(double lat1, double lon1, double lat2, double lon2) {
        double dx = (lon2 - lon1) * Math.cos(Math.toRadians((lat1 + lat2) / 2));
        double dy = lat2 - lat1;
        return Math.hypot(dx, dy) * METRES_PER_DEGREE;
    }

    /** Spatial hash of entry indexes, for "anything similar within the radius" lookups. */
    private static final class Grid {
        private final List<Entry> entries;
        private final Map<Long, List<Integer>> cells = new HashMap<>();

        Grid(List<Entry> entries) {
            this.entries = entries;
        }

        void add(int index) {
            Entry e = entries.get(index);
            cells.computeIfAbsent(key(cellX(e.lon()), cellY(e.lat())), k -> new ArrayList<>()).add(index);
        }

        int findDuplicate(Entry x) {
            long cx = cellX(x.lon());
            long cy = cellY(x.lat());
            double cellWidthM = CELL_DEG * METRES_PER_DEGREE * Math.cos(Math.toRadians(x.lat()));
            long rx = (long) Math.ceil(DUPLICATE_RADIUS_M / Math.max(cellWidthM, 1));
            long ry = (long) Math.ceil(DUPLICATE_RADIUS_M / (CELL_DEG * METRES_PER_DEGREE));
            int best = -1;
            double bestDistance = Double.MAX_VALUE;
            for (long dx = -rx; dx <= rx; dx++) {
                for (long dy = -ry; dy <= ry; dy++) {
                    List<Integer> list = cells.get(key(cx + dx, cy + dy));
                    if (list == null) continue;
                    for (int i : list) {
                        Entry e = entries.get(i);
                        double d = distanceMetres(x.lat(), x.lon(), e.lat(), e.lon());
                        if (d <= DUPLICATE_RADIUS_M && d < bestDistance && NameMatcher.similar(x.name(), e.name())) {
                            best = i;
                            bestDistance = d;
                        }
                    }
                }
            }
            return best;
        }

        private static long cellX(double lon) {
            return (long) Math.floor(lon / CELL_DEG);
        }

        private static long cellY(double lat) {
            return (long) Math.floor(lat / CELL_DEG);
        }

        private static long key(long x, long y) {
            return (x << 32) ^ (y & 0xFFFFFFFFL);
        }
    }
}
