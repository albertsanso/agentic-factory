package dev.asf.governance.core;

import java.time.Instant;

/** Who made a policy version the active one. {@code previous} is null for the first activation, by the system. */
public record PolicyActivationDetails(
        String version, String previous, String actor, Instant activatedAt, String reason) {}
