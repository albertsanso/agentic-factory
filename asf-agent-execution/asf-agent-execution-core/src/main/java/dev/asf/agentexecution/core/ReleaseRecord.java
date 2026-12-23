package dev.asf.agentexecution.core;

import java.time.Instant;

/** One release, as the history shows it. {@code releasedBy} is null for the one that no person made. */
public record ReleaseRecord(
        String version, String releasedBy, Instant releasedAt, String reason, boolean evaluated) {}
