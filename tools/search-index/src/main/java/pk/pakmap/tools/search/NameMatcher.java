package pk.pakmap.tools.search;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Decides whether two place names refer to the same place ("KFC" / "K.F.C",
 * "Al-Habib Restaurant" / "Al Habib"), tolerant of punctuation, case, spacing and small typos.
 */
final class NameMatcher {

    /** The shorter name must be at least this long to count as contained in the longer one. */
    static final int MIN_CONTAINED_LENGTH = 4;
    /** Share of common words (Jaccard) above which names match. */
    static final double MIN_WORD_OVERLAP = 0.6;
    /** Edit-distance similarity (1 - distance / longer length) above which names match. */
    static final double MIN_SPELLING_SIMILARITY = 0.8;

    private NameMatcher() {}

    static boolean similar(String a, String b) {
        String na = normalize(a);
        String nb = normalize(b);
        if (na.isEmpty() || nb.isEmpty()) return false;
        if (na.equals(nb)) return true;

        String ca = na.replace(" ", "");
        String cb = nb.replace(" ", "");
        if (ca.equals(cb)) return true;

        String shorter = ca.length() <= cb.length() ? ca : cb;
        String longer = shorter == ca ? cb : ca;
        if (shorter.length() >= MIN_CONTAINED_LENGTH && longer.contains(shorter)) return true;

        if (wordOverlap(na, nb) >= MIN_WORD_OVERLAP) return true;
        return 1.0 - (double) levenshtein(ca, cb) / longer.length() >= MIN_SPELLING_SIMILARITY;
    }

    /** Lower case, accents removed, anything but letters and digits turned into single spaces. */
    static String normalize(String s) {
        String folded = Normalizer.normalize(s, Normalizer.Form.NFKD)
            .replaceAll("\\p{M}+", "")
            .toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(folded.length());
        boolean space = true;
        for (int i = 0; i < folded.length(); ) {
            int cp = folded.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isLetterOrDigit(cp)) {
                out.appendCodePoint(cp);
                space = false;
            } else if (!space) {
                out.append(' ');
                space = true;
            }
        }
        return out.toString().trim();
    }

    private static double wordOverlap(String a, String b) {
        Set<String> wa = new HashSet<>(Arrays.asList(a.split(" ")));
        Set<String> wb = new HashSet<>(Arrays.asList(b.split(" ")));
        Set<String> union = new HashSet<>(wa);
        union.addAll(wb);
        wa.retainAll(wb);
        return (double) wa.size() / union.size();
    }

    private static int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[b.length()];
    }
}
