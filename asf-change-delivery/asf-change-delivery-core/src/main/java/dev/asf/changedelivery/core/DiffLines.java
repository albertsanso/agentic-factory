package dev.asf.changedelivery.core;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The lines of a Git patch on which the platform accepts a comment: those of the new side of a hunk, added or
 * context.
 */
public final class DiffLines {

    private static final Pattern HUNK = Pattern.compile("^@@ -\\d+(?:,(\\d+))? \\+(\\d+)(?:,(\\d+))? @@.*");

    private DiffLines() {}

    public static Map<String, Set<Integer>> of(byte[] patch) {
        var lines = new HashMap<String, Set<Integer>>();
        String file = null;
        int oldLeft = 0;
        int newLeft = 0;
        int line = 0;
        for (var text : new String(patch, StandardCharsets.UTF_8).split("\n", -1)) {
            if (oldLeft > 0 || newLeft > 0) {
                if (text.startsWith("\\")) {
                    continue;
                }
                if (text.startsWith("-")) {
                    oldLeft--;
                    continue;
                }
                if (!text.startsWith("+")) {
                    oldLeft--;
                }
                newLeft--;
                if (file != null) {
                    lines.computeIfAbsent(file, _ -> new HashSet<>()).add(line);
                }
                line++;
            } else if (text.startsWith("+++ ")) {
                file = path(text.substring(4));
            } else {
                var hunk = HUNK.matcher(text);
                if (hunk.matches()) {
                    oldLeft = hunk.group(1) == null ? 1 : Integer.parseInt(hunk.group(1));
                    line = Integer.parseInt(hunk.group(2));
                    newLeft = hunk.group(3) == null ? 1 : Integer.parseInt(hunk.group(3));
                }
            }
        }
        return lines;
    }

    /** The path of a {@code +++} line, or null for a deleted file. Git quotes names with unusual bytes. */
    private static String path(String name) {
        var tab = name.indexOf('\t');
        var text = tab < 0 ? name : name.substring(0, tab);
        if (text.startsWith("\"") && text.endsWith("\"")) {
            text = unquote(text.substring(1, text.length() - 1));
        }
        return text.startsWith("b/") ? text.substring(2) : null;
    }

    private static String unquote(String quoted) {
        var bytes = new ByteArrayOutputStream();
        var source = quoted.getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < source.length; i++) {
            if (source[i] != '\\' || i + 1 == source.length) {
                bytes.write(source[i]);
                continue;
            }
            var next = (char) source[++i];
            if (next >= '0' && next <= '7' && i + 2 < source.length) {
                bytes.write(Integer.parseInt(new String(source, i, 3, StandardCharsets.US_ASCII), 8));
                i += 2;
            } else {
                bytes.write(switch (next) {
                    case 't' -> '\t';
                    case 'n' -> '\n';
                    case 'r' -> '\r';
                    default -> next;
                });
            }
        }
        return bytes.toString(StandardCharsets.UTF_8);
    }
}
