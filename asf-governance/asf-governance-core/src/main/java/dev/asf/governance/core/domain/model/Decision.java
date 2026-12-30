package dev.asf.governance.core.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * What {@code approver} decided for {@code role} about the change {@code changeDigest}: an approval, or else a
 * request for changes with a {@code comment}. An approval has none. {@code meaning} is what the signature of a signed
 * approval says, in words of the factory, and null without one.
 */
public record Decision(
        String role,
        String approver,
        boolean approved,
        String comment,
        String changeDigest,
        Instant decidedAt,
        String meaning) {

    public Decision {
        Objects.requireNonNull(role, "role must not be null");
        Objects.requireNonNull(approver, "approver must not be null");
        Objects.requireNonNull(changeDigest, "changeDigest must not be null");
        Objects.requireNonNull(decidedAt, "decidedAt must not be null");
    }

    /** A decision that was not signed. */
    public Decision(
            String role, String approver, boolean approved, String comment, String changeDigest, Instant decidedAt) {
        this(role, approver, approved, comment, changeDigest, decidedAt, null);
    }

    public boolean signed() {
        return meaning != null;
    }
}
