package dev.asf.platform.github;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Removes a token, in the forms in which it can come back, from text that may reach a log or a person. */
public final class Redaction {

    private Redaction() {}

    public static String remove(String text, String token) {
        if (text == null || token == null || token.isEmpty()) {
            return text;
        }
        var basic = Base64.getEncoder().encodeToString(("x-access-token:" + token).getBytes(StandardCharsets.UTF_8));
        return text.replace(basic, "***").replace(token, "***");
    }

    /** At most {@code lines} lines and 400 characters, without the token. */
    public static String summary(String text, String token, int lines) {
        var clean = remove(text == null ? "" : text, token).strip();
        var shown = clean.lines().map(String::strip).filter(line -> !line.isEmpty()).limit(lines)
                .collect(java.util.stream.Collectors.joining(" / "));
        return shown.length() <= 400 ? shown : shown.substring(0, 399) + "…";
    }
}
