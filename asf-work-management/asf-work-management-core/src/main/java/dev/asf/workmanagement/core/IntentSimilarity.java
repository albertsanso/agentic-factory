package dev.asf.workmanagement.core;

import java.text.Normalizer;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Finds the open work whose words say that it asks for the same as an intent. It knows words and no meaning, so it
 * misses what is worded differently.
 */
public final class IntentSimilarity {

    public static final int MAX_MATCHES = 3;

    /** Both limits separate the pairs of {@code similar-intents.txt}, the examples of the test. */
    private static final double MIN_SCORE = 0.6;

    private static final int MIN_SHARED_WORDS = 3;

    /** Above every score, so that no other match takes the place of the same text. */
    private static final double SAME_TEXT = 2;

    private static final double NO_MATCH = 0;

    private static final int FIRST_LINE = 2;
    private static final int OTHER_LINES = 1;

    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern BETWEEN_WORDS = Pattern.compile("[^\\p{L}\\p{N}]+");

    private static final Set<String> STOP_WORDS = Set.of(
            "a", "all", "also", "an", "and", "any", "are", "as", "at", "be", "but", "by", "can", "could", "do", "does",
            "for", "from", "had", "has", "have", "he", "her", "his", "how", "i", "if", "in", "into", "is", "it", "its",
            "just", "me", "must", "my", "need", "needs", "no", "not", "of", "on", "or", "our", "please", "shall", "she",
            "should", "so", "some", "that", "the", "their", "them", "then", "there", "these", "they", "this", "those",
            "to", "us", "want", "was", "we", "were", "what", "when", "where", "which", "while", "who", "will", "with",
            "would", "you", "your");

    private IntentSimilarity() {}

    /** At most {@link #MAX_MATCHES}, best first, and the newest first among equals. */
    public static List<OpenWork> matches(String text, Collection<OpenWork> open) {
        record Match(OpenWork work, double score) {}
        return open.stream()
                .map(work -> new Match(work, score(text, work.text())))
                .filter(match -> match.score() > NO_MATCH)
                .sorted(Comparator.comparingDouble(Match::score)
                        .thenComparing(match -> match.work().receivedAt())
                        .reversed())
                .limit(MAX_MATCHES)
                .map(Match::work)
                .toList();
    }

    /** The weight of the shared words in that of the lighter text: a line can ask for what a long text describes. */
    private static double score(String one, String other) {
        var plain = plain(one);
        if (!plain.isEmpty() && plain.equals(plain(other))) {
            return SAME_TEXT;
        }
        var first = weights(one);
        var second = weights(other);
        var shared = first.keySet().stream().filter(second::containsKey).toList();
        if (shared.size() < MIN_SHARED_WORDS) {
            return NO_MATCH;
        }
        var weight = shared.stream().mapToInt(word -> Math.min(first.get(word), second.get(word))).sum();
        var score = (double) weight / Math.min(total(first), total(second));
        return score < MIN_SCORE ? NO_MATCH : score;
    }

    private static int total(Map<String, Integer> weights) {
        return weights.values().stream().mapToInt(Integer::intValue).sum();
    }

    private static Map<String, Integer> weights(String text) {
        var weights = new HashMap<String, Integer>();
        var lines = text.strip().split("\\R", 2);
        for (int i = 0; i < lines.length; i++) {
            var weight = i == 0 ? FIRST_LINE : OTHER_LINES;
            words(lines[i])
                    .filter(word -> !STOP_WORDS.contains(word))
                    .map(IntentSimilarity::stem)
                    .forEach(word -> weights.merge(word, weight, Math::max));
        }
        return weights;
    }

    private static List<String> plain(String text) {
        return words(text).toList();
    }

    private static Stream<String> words(String text) {
        var letters = MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFKD)).replaceAll("");
        return BETWEEN_WORDS.splitAsStream(letters.toLowerCase(Locale.ROOT)).filter(word -> !word.isEmpty());
    }

    /** The same for the singular and the plural of a word, and not meant to be read: "query" and "queries" give "queri". */
    private static String stem(String word) {
        if (word.length() <= 3) {
            return word;
        }
        var stem = word;
        if (stem.endsWith("s") && !stem.endsWith("ss") && !stem.endsWith("us") && !stem.endsWith("is")) {
            stem = stem.substring(0, stem.length() - 1);
        }
        if (stem.endsWith("e")) {
            stem = stem.substring(0, stem.length() - 1);
        }
        return stem.endsWith("y") ? stem.substring(0, stem.length() - 1) + "i" : stem;
    }
}
