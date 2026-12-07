package pk.pakmap.tools.search;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Reads extra places (tools/places/fetch_overture_places.py output) from a CSV or CSV.gz file
 * with the header {@code name,category,detail,kind,area,address,lat,lon,confidence}.
 * Fields may be quoted ("a, b" / "say ""hi""") but must not contain line breaks.
 */
final class PlaceCsv {

    /** Merged places rank below every map-derived POI (10): base + confidence share. */
    static final int RANK_BASE = 5;
    static final int RANK_CONFIDENCE_SPAN = 4;

    private static final String[] REQUIRED = {"name", "category", "kind", "lat", "lon"};

    private PlaceCsv() {}

    static List<Entry> read(File file) throws IOException {
        try (InputStream raw = new FileInputStream(file);
             InputStream in = file.getName().endsWith(".gz") ? new GZIPInputStream(raw) : raw;
             BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String header = r.readLine();
            if (header == null) throw new IOException(file + ": empty file");
            Map<String, Integer> col = columns(parseLine(header.replace("﻿", "")));
            for (String c : REQUIRED) {
                if (!col.containsKey(c)) throw new IOException(file + ": missing column '" + c + "'");
            }
            List<Entry> out = new ArrayList<>();
            String line;
            int lineNo = 1;
            while ((line = r.readLine()) != null) {
                lineNo++;
                if (line.isBlank()) continue;
                List<String> f = parseLine(line);
                try {
                    out.add(toEntry(f, col));
                } catch (RuntimeException e) {
                    throw new IOException(file + ":" + lineNo + ": " + e.getMessage(), e);
                }
            }
            return out;
        }
    }

    static Entry toEntry(List<String> f, Map<String, Integer> col) {
        String confidence = get(f, col, "confidence");
        double conf = confidence == null ? 0 : Double.parseDouble(confidence);
        return new Entry(
            require(f, col, "name"),
            require(f, col, "kind"),
            require(f, col, "category"),
            get(f, col, "detail"),
            get(f, col, "area"),
            Double.parseDouble(require(f, col, "lat")),
            Double.parseDouble(require(f, col, "lon")),
            rank(conf));
    }

    /** Search rank for a merged place: 5 (unsure) … 9 (certain), below map POIs. */
    static int rank(double confidence) {
        double c = Math.max(0, Math.min(1, confidence));
        return RANK_BASE + (int) Math.round(c * RANK_CONFIDENCE_SPAN);
    }

    /** Splits one CSV line (RFC 4180 quoting, no embedded line breaks). */
    static List<String> parseLine(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    cur.append(ch);
                }
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == ',') {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
        }
        if (quoted) throw new IllegalArgumentException("unterminated quote");
        out.add(cur.toString());
        return out;
    }

    private static Map<String, Integer> columns(List<String> header) {
        Map<String, Integer> m = new HashMap<>();
        for (int i = 0; i < header.size(); i++) m.put(header.get(i).trim(), i);
        return m;
    }

    private static String get(List<String> f, Map<String, Integer> col, String name) {
        Integer i = col.get(name);
        if (i == null || i >= f.size()) return null;
        String v = f.get(i).trim();
        return v.isEmpty() ? null : v;
    }

    private static String require(List<String> f, Map<String, Integer> col, String name) {
        String v = get(f, col, name);
        if (v == null) throw new IllegalArgumentException("empty '" + name + "'");
        return v;
    }
}
