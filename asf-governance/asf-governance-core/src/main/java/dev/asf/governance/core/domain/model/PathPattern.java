package dev.asf.governance.core.domain.model;

import java.util.regex.Pattern;

/**
 * A pattern for paths from the root of a repository. {@code *} and {@code ?} stay within a name, {@code **}
 * crosses directories, and, as in {@code .gitignore}, {@code **}{@code /} also matches no directory. Upper and
 * lower case are the same. Every other character means itself.
 */
public record PathPattern(String text) {

    public PathPattern {
        if (text == null || text.isBlank() || text.startsWith("/")) {
            throw new IllegalArgumentException(
                    "A path pattern must not be empty or start with '/': '%s'".formatted(text));
        }
    }

    public boolean matches(String path) {
        return compile(text).matcher(path).matches();
    }

    private static Pattern compile(String text) {
        var regex = new StringBuilder();
        for (int i = 0; i < text.length(); ) {
            var segmentStart = i == 0 || text.charAt(i - 1) == '/';
            if (segmentStart && text.startsWith("**/", i)) {
                regex.append("(?:.*/)?");
                i += 3;
            } else if (text.startsWith("**", i)) {
                regex.append(".*");
                i += 2;
            } else if (text.charAt(i) == '*') {
                regex.append("[^/]*");
                i++;
            } else if (text.charAt(i) == '?') {
                regex.append("[^/]");
                i++;
            } else {
                var character = Character.toString(text.codePointAt(i));
                regex.append(Pattern.quote(character));
                i += character.length();
            }
        }
        return Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.DOTALL);
    }
}
