package dev.asf.toolgateway.core.domain.model;

import java.util.regex.Pattern;

/**
 * A pattern of an argument rule, with the syntax of {@code config/risk.yaml}: {@code *} and {@code ?} stay
 * within a name, {@code **} crosses directories, {@code **}{@code /} also matches no directory, and upper and
 * lower case are the same. Every other character means itself.
 */
public record GlobPattern(String text) {

    public GlobPattern {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("A pattern must not be empty");
        }
    }

    public boolean matches(String value) {
        return compile(text).matcher(value).matches();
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
