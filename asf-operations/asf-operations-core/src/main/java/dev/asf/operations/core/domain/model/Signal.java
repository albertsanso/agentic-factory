package dev.asf.operations.core.domain.model;

import java.util.Objects;

/**
 * One measure of a repository. {@code by} is the relative change that counts, 0.5 for half, and a value below
 * {@code floor} never counts: the one after for a signal that gets worse when it rises, and the one before otherwise.
 */
public record Signal(String name, String query, Worse worse, double by, double floor) {

    public Signal {
        Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(query, "query must not be null");
        Objects.requireNonNull(worse, "worse must not be null");
    }
}
