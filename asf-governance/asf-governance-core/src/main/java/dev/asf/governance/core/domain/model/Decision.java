package dev.asf.governance.core.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * What {@code approver} decided for {@code role} about the change {@code changeDigest}: an approval, or else a
 * request for changes with a {@code comment}. An approval has none.
 */
public record Decision(
        String role, String approver, boolean approved, String comment, String changeDigest, Instant decidedAt) {

    public Decision {
        Objects.requireNonNull(role, "role must not be null");
        Objects.requireNonNull(approver, "approver must not be null");
        Objects.requireNonNull(changeDigest, "changeDigest must not be null");
        Objects.requireNonNull(decidedAt, "decidedAt must not be null");
    }
}
