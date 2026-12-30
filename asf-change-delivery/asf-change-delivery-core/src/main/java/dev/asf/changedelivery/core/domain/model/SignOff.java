package dev.asf.changedelivery.core.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * What a person decided about a release for one approver role. {@code comment} is null for an approval without one.
 * {@code meaning} is what a signature says, in words of the factory, and null without one.
 */
public record SignOff(String role, String person, boolean approved, String comment, Instant decidedAt, String meaning) {

    public SignOff {
        Objects.requireNonNull(role, "role must not be null");
        Objects.requireNonNull(person, "person must not be null");
        Objects.requireNonNull(decidedAt, "decidedAt must not be null");
    }

    public boolean signed() {
        return meaning != null;
    }
}
