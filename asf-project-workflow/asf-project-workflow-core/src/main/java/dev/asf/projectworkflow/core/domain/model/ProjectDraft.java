package dev.asf.projectworkflow.core.domain.model;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Objects;

/**
 * What somebody has entered for a project that does not exist yet, so that another operator, or the same one in another
 * browser, can go on. Nothing reads {@code content} but the form that wrote it: only its size is checked.
 */
public record ProjectDraft(ProjectKey key, String content, String changedBy, Instant changedAt) {

    public static final int MAX_BYTES = 64 * 1024;

    public ProjectDraft {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(content, "content must not be null");
        Objects.requireNonNull(changedBy, "changedBy must not be null");
        Objects.requireNonNull(changedAt, "changedAt must not be null");
        if (tooLarge(content)) {
            throw new IllegalArgumentException("A draft holds at most %d bytes".formatted(MAX_BYTES));
        }
    }

    public static boolean tooLarge(String content) {
        return content.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES;
    }
}
