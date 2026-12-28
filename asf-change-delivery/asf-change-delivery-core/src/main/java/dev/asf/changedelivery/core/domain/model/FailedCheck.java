package dev.asf.changedelivery.core.domain.model;

import java.util.Objects;

/** A check that failed. {@code url} is its address on the platform, or null where that names none. */
public record FailedCheck(String name, String url) {

    public FailedCheck {
        Objects.requireNonNull(name, "name must not be null");
    }
}
