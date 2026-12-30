package dev.asf.changedelivery.core.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * What a person says about open points of a release, in place of a test or of a work item. {@code covers} are the keys
 * of the points. Whoever made one does not sign the release.
 */
public record Statement(UUID id, String author, Instant at, String text, List<String> covers) {

    public static final int MAX_TEXT = 4_000;

    public Statement {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(author, "author must not be null");
        Objects.requireNonNull(at, "at must not be null");
        if (text == null || text.isBlank() || text.length() > MAX_TEXT) {
            throw new IllegalArgumentException("A statement needs a text of at most %d characters".formatted(MAX_TEXT));
        }
        covers = List.copyOf(covers);
        if (covers.isEmpty()) {
            throw new IllegalArgumentException("A statement covers at least one open point");
        }
    }
}
