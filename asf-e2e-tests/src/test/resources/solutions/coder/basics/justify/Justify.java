import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Sets text in lines of one width. */
final class Justify {

    private static final Pattern BLANK = Pattern.compile("(?m)^\\s*$", Pattern.UNICODE_CHARACTER_CLASS);

    static List<String> lines(String text, int width) {
        if (width < 2) {
            throw new IllegalArgumentException("width " + width);
        }
        var lines = new ArrayList<String>();
        for (var paragraph : BLANK.split(text)) {
            if (paragraph.isBlank()) {
                continue;
            }
            if (!lines.isEmpty()) {
                lines.add("");
            }
            paragraph(paragraph.strip().split("\\s+"), width, lines);
        }
        return lines;
    }

    private static void paragraph(String[] words, int width, List<String> lines) {
        var waiting = new ArrayDeque<>(List.of(words));
        var line = new ArrayList<String>();
        var used = 0;
        var full = 0;
        while (!waiting.isEmpty()) {
            var word = waiting.peek();
            var length = word.codePointCount(0, word.length());
            if (length > width) {
                if (!line.isEmpty()) {
                    lines.add(set(line, width, full++));
                    line.clear();
                    used = 0;
                }
                var cut = word.offsetByCodePoints(0, width - 1);
                lines.add(word.substring(0, cut) + "-");
                full++;
                waiting.poll();
                waiting.push(word.substring(cut));
            } else if (line.isEmpty() || used + 1 + length <= width) {
                used += (line.isEmpty() ? 0 : 1) + length;
                line.add(waiting.poll());
            } else {
                lines.add(set(line, width, full++));
                line.clear();
                used = 0;
            }
        }
        if (!line.isEmpty()) {
            lines.add(String.join(" ", line));
        }
    }

    private static String set(List<String> words, int width, int index) {
        if (words.size() == 1) {
            return words.getFirst();
        }
        var gaps = words.size() - 1;
        var spaces = width - words.stream().mapToInt(w -> w.codePointCount(0, w.length())).sum();
        var text = new StringBuilder(words.getFirst());
        for (int gap = 0; gap < gaps; gap++) {
            var position = index % 2 == 0 ? gap : gaps - 1 - gap;
            text.append(" ".repeat(spaces / gaps + (position < spaces % gaps ? 1 : 0)));
            text.append(words.get(gap + 1));
        }
        return text.toString();
    }
}
