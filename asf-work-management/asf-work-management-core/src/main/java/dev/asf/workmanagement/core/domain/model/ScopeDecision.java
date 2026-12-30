package dev.asf.workmanagement.core.domain.model;

import java.time.Instant;

/**
 * What a person decided for one approver role. {@code comment} is null for an approval without one. {@code meaning} is
 * what the signature of a signed approval says, in words of the factory, and null without one.
 */
public record ScopeDecision(
        String role, String person, boolean approved, String comment, Instant decidedAt, String meaning) {

    /** A decision that was not signed. */
    public ScopeDecision(String role, String person, boolean approved, String comment, Instant decidedAt) {
        this(role, person, approved, comment, decidedAt, null);
    }

    public boolean signed() {
        return meaning != null;
    }
}
