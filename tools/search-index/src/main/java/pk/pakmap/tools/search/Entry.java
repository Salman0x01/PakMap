package pk.pakmap.tools.search;

/**
 * One row of the search index's {@code place} table, before ids and areas are assigned.
 *
 * @param keywords extra words for full-text search only (e.g. "mobile phone store"); null if none
 * @param area     locality to fall back on when no nearby town is known; null if none
 */
record Entry(String name, String kind, String category, String keywords, String area,
             double lat, double lon, int rank) {

    static final String KIND_POI = "poi";

    Entry(String name, String kind, String category, double lat, double lon, int rank) {
        this(name, kind, category, null, null, lat, lon, rank);
    }

    Entry withCategory(String newCategory, String newKeywords) {
        return new Entry(name, kind, newCategory, newKeywords, area, lat, lon, rank);
    }

    /** Text for the FTS {@code category} column: the category plus any extra keywords. */
    String ftsCategory() {
        if (category == null) return keywords;
        String c = category.replace('_', ' ');
        return keywords == null || keywords.isBlank() ? c : c + ' ' + keywords;
    }
}
