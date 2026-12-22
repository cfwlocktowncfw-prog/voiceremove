package dev.voiceremove.core;

import java.util.*;

/** Matches a spoken phrase against names built from the block registry. */
public final class BlockMatcher {
    public record Match(String blockId, double score, boolean ambiguous, List<String> candidates) {}

    private static final double MIN_SCORE = 0.75;
    private final Map<String, String> names = new LinkedHashMap<>();   // normalised name -> id
    private final Map<String, String> aliases = new HashMap<>();

    /** Adds a display name (any language) for a block. The first block to claim a name keeps it. */
    public void addName(String blockId, String name) {
        String n = Text.stripCommand(Text.normalize(name));
        if (!n.isEmpty()) names.putIfAbsent(n, blockId);
    }

    public void addBlock(String blockId, String... displayNames) {
        for (String d : displayNames) addName(blockId, d);
        addName(blockId, blockId.substring(blockId.indexOf(':') + 1));
    }

    public void addAlias(String spoken, String blockId) {
        aliases.put(Text.stripCommand(Text.normalize(spoken)), blockId);
    }

    public int size() { return names.size(); }

    /** English phrases the recogniser should expect: block names, aliases and command words. */
    public List<String> englishVocabulary() {
        Set<String> words = new TreeSet<>(List.of("remove", "delete", "all", "the", "undo", "cancel", "stop"));
        for (Set<String> source : List.of(names.keySet(), aliases.keySet())) {
            for (String n : source) if (n.matches("[a-z ]+")) words.add(n);
        }
        return new ArrayList<>(words);
    }

    public Optional<Match> match(String spoken) {
        String q = Text.stripCommand(Text.normalize(spoken));
        if (q.isEmpty()) return Optional.empty();
        List<String> forms = new ArrayList<>(List.of(q));
        if (q.endsWith("s")) forms.add(q.substring(0, q.length() - 1));   // "oak logs"
        for (String f : forms) {
            String id = aliases.containsKey(f) ? aliases.get(f) : names.get(f);
            if (id != null) return Optional.of(new Match(id, 1.0, false, List.of(id)));
        }

        boolean arabic = Text.isArabic(q);
        String qs = Text.skeleton(q).replace(" ", "");
        Map<String, Double> best = new HashMap<>();
        for (Map.Entry<String, String> e : names.entrySet()) {
            String name = e.getKey();
            double score = 0;
            if (arabic == Text.isArabic(name)) {
                for (String f : forms) score = Math.max(score, similarity(f, name));
            } else if (arabic && qs.length() >= 2) {
                // Arabic transliteration of an English name; capped below an exact match.
                score = 0.95 * similarity(qs, Text.skeleton(name).replace(" ", ""));
            }
            if (score >= MIN_SCORE) best.merge(e.getValue(), score, Math::max);
        }
        if (best.isEmpty()) return Optional.empty();
        List<Map.Entry<String, Double>> ranked = new ArrayList<>(best.entrySet());
        ranked.sort(Map.Entry.<String, Double>comparingByValue().reversed()
            .thenComparing(Map.Entry.comparingByKey()));
        double top = ranked.get(0).getValue();
        List<String> close = ranked.stream().filter(e -> top - e.getValue() < 0.04)
            .limit(5).map(Map.Entry::getKey).toList();
        return Optional.of(new Match(ranked.get(0).getKey(), top, close.size() > 1, close));
    }

    static double similarity(String a, String b) {
        int max = Math.max(a.length(), b.length());
        if (max == 0) return 0;
        if (Math.abs(a.length() - b.length()) > max * (1 - MIN_SCORE) + 1) return 0;
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev; prev = cur; cur = t;
        }
        return 1.0 - (double) prev[b.length()] / max;
    }
}
