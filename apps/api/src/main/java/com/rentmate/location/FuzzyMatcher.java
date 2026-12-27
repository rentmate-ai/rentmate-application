package com.rentmate.location;

import java.util.List;
import java.util.Locale;

/** Pure deterministic text normalization and typo-tolerant similarity scoring. */
public final class FuzzyMatcher {

    private FuzzyMatcher() {}

    public static String normalize(String input) {
        if (input == null) {
            return "";
        }
        return input.trim()
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    /**
     * Computes a similarity score in [0.0, 1.0] against a primary name and optional aliases.
     * Prioritizes exact > prefix > substring > edit-distance fuzzy match.
     */
    public static double scoreAgainst(String rawQuery, String primaryName, List<String> aliases) {
        String q = normalize(rawQuery);
        if (q.isEmpty()) {
            return 0.0;
        }
        double best = scoreSingle(q, normalize(primaryName));
        if (aliases != null) {
            for (String alias : aliases) {
                double aliasScore = scoreSingle(q, normalize(alias)) * 0.96;
                if (aliasScore > best) {
                    best = aliasScore;
                }
            }
        }
        return best;
    }

    private static double scoreSingle(String q, String candidate) {
        if (candidate.isEmpty()) {
            return 0.0;
        }
        if (candidate.equals(q)) {
            return 1.0;
        }
        if (candidate.startsWith(q)) {
            return 0.92;
        }
        if (candidate.contains(q)) {
            return 0.82;
        }
        if (candidate.length() >= 4 && (" " + q + " ").contains(" " + candidate + " ")) {
            return 0.80 + Math.min(0.12, candidate.length() * 0.005);
        }
        int distance = levenshtein(q, candidate);
        int maxLen = Math.max(q.length(), candidate.length());
        double ratio = 1.0 - ((double) distance / maxLen);
        int maxAllowedEdits = q.length() <= 4 ? 1 : 2;
        if (distance <= maxAllowedEdits || ratio >= 0.72) {
            return Math.max(0.55, ratio * 0.88);
        }
        // Check token-level prefix/fuzzy match (e.g. "hitec" vs "hitec city")
        for (String token : candidate.split(" ")) {
            if (token.startsWith(q)) {
                return 0.85;
            }
            int tokenDist = levenshtein(q, token);
            if (token.length() >= 3 && tokenDist <= maxAllowedEdits) {
                return 0.75;
            }
        }
        return 0.0;
    }

    public static int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] curr = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            curr[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev;
            prev = curr;
            curr = tmp;
        }
        return prev[b.length()];
    }
}
