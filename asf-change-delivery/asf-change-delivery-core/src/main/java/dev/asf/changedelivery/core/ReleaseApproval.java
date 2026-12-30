package dev.asf.changedelivery.core;

import java.time.Instant;
import java.util.List;

/** A release that waits for a person: {@code roles} are those that they could sign it as. */
public record ReleaseApproval(
        String project,
        int number,
        String version,
        List<String> roles,
        String digest,
        boolean needsSignature,
        String submittedBy,
        Instant submittedAt) {}
