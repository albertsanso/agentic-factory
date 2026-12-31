package dev.asf.workmanagement.core.domain.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/** What a campaign asks for in each of its repositories. */
public record Brief(String title, String instructions, List<Criterion> criteria) {

    /** An acceptance criterion with its ID, which the factory gives ({@code C1}, {@code C2}, ...). */
    public record Criterion(String id, String text) {}

    public Brief {
        Objects.requireNonNull(title, "title must not be null");
        Objects.requireNonNull(instructions, "instructions must not be null");
        criteria = List.copyOf(criteria);
    }

    /** The SHA-256 of all of it, each part with its length, so that no text can pose as another part. */
    public String sha256() {
        var text = new StringBuilder();
        part(text, title);
        part(text, instructions);
        criteria.forEach(criterion -> {
            part(text, criterion.id());
            part(text, criterion.text());
        });
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256")
                            .digest(text.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void part(StringBuilder text, String part) {
        text.append(part.length()).append(':').append(part);
    }
}
