package pk.pakmap.tools.search;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class PlaceMergerTest {

    private static final double LAT = 34.0405;
    private static final double LON = 71.5153;
    /** About 11 m of latitude. */
    private static final double STEP = 0.0001;

    private static Entry osm(String name, String category, double lat, double lon) {
        return new Entry(name, Entry.KIND_POI, category, lat, lon, 10);
    }

    private static Entry extra(String name, String category, double lat, double lon, int rank) {
        return new Entry(name, Entry.KIND_POI, category, "detail words", "Peshawar", lat, lon, rank);
    }

    @Test
    public void similarNames() {
        assertTrue(NameMatcher.similar("KFC", "K.F.C"));
        assertTrue(NameMatcher.similar("Al-Habib Restaurant", "Al Habib restaurant"));
        assertTrue(NameMatcher.similar("Shell", "Shell Petrol Pump"));
        assertTrue(NameMatcher.similar("Bundu Khan", "Bundoo Khan"));
        assertTrue(NameMatcher.similar("Café Zouk", "Cafe Zouk"));
        assertFalse(NameMatcher.similar("PSO", "Shell"));
        assertFalse(NameMatcher.similar("Pizza Hut", "Pizza Point"));
        assertFalse(NameMatcher.similar("", "Shell"));
    }

    @Test
    public void duplicateNearbyIsDropped() {
        List<Entry> entries = new ArrayList<>(List.of(osm("Shell Petrol Pump", "fuel", LAT, LON)));
        PlaceMerger.Stats s = PlaceMerger.merge(entries, List.of(extra("Shell", "fuel", LAT + 5 * STEP, LON, 8)));
        assertEquals(new PlaceMerger.Stats(0, 1, 0), s);
        assertEquals(1, entries.size());
        assertEquals("Shell Petrol Pump", entries.get(0).name());
    }

    @Test
    public void sameNameFarAwayIsKept() {
        List<Entry> entries = new ArrayList<>(List.of(osm("Shell", "fuel", LAT, LON)));
        // ~200 m north: another branch.
        PlaceMerger.Stats s = PlaceMerger.merge(entries, List.of(extra("Shell", "fuel", LAT + 18 * STEP, LON, 8)));
        assertEquals(1, s.added());
        assertEquals(2, entries.size());
    }

    @Test
    public void differentNameNearbyIsKept() {
        List<Entry> entries = new ArrayList<>(List.of(osm("PSO", "fuel", LAT, LON)));
        PlaceMerger.merge(entries, List.of(extra("Mobile Zone", "shop", LAT + STEP, LON, 8)));
        assertEquals(2, entries.size());
    }

    @Test
    public void roadsAndTownsAreNotDuplicates() {
        List<Entry> entries = new ArrayList<>(List.of(new Entry("Warsak Road", "road", "primary", LAT, LON, 35)));
        PlaceMerger.merge(entries, List.of(extra("Warsak Road", "shop", LAT, LON, 8)));
        assertEquals(2, entries.size());
    }

    @Test
    public void genericMapPoiTakesTheBetterCategory() {
        List<Entry> entries = new ArrayList<>(List.of(osm("Pizza Hut", "building", LAT, LON)));
        PlaceMerger.Stats s = PlaceMerger.merge(entries, List.of(extra("Pizza Hut", "fast_food", LAT, LON + STEP, 8)));
        assertEquals(new PlaceMerger.Stats(0, 0, 1), s);
        assertEquals("fast_food", entries.get(0).category());
        assertEquals(10, entries.get(0).rank());
        assertEquals("fast food detail words", entries.get(0).ftsCategory());
    }

    @Test
    public void extraPlacesAreDeduplicatedAmongThemselvesKeepingTheMostConfident() {
        List<Entry> entries = new ArrayList<>();
        PlaceMerger.Stats s = PlaceMerger.merge(entries, List.of(
            extra("Chen One", "shop", LAT, LON, 6),
            extra("Chen One Store", "shop", LAT + STEP, LON, 9)));
        assertEquals(1, s.added());
        assertEquals(1, s.duplicates());
        assertEquals(9, entries.get(0).rank());
    }

    @Test
    public void csvLineParsingAndRank() {
        assertEquals(List.of("a", "b, c", "say \"hi\"", ""), PlaceCsv.parseLine("a,\"b, c\",\"say \"\"hi\"\"\","));
        Map<String, Integer> col = Map.of("name", 0, "category", 1, "kind", 2, "lat", 3, "lon", 4, "confidence", 5);
        Entry e = PlaceCsv.toEntry(PlaceCsv.parseLine("Chen One,shop,poi,34.1,71.5,0.75"), col);
        assertEquals("shop", e.category());
        assertEquals(PlaceCsv.RANK_BASE + 3, e.rank());
        assertTrue(e.rank() < 10);
        assertEquals(PlaceCsv.RANK_BASE, PlaceCsv.rank(-1));
        assertEquals(PlaceCsv.RANK_BASE + PlaceCsv.RANK_CONFIDENCE_SPAN, PlaceCsv.rank(2));
    }
}
