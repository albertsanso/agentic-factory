package dev.asf.changedelivery.core;

import java.time.Instant;
import java.util.Set;

/** {@code submittedAt} is null for a release that does not wait. */
public record ReleaseWaiting(
        String version, boolean waiting, boolean needsSignature, Instant submittedAt, Set<String> deciders) {}
