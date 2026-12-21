package dev.asf.quality.core;

import java.util.UUID;

/** A verification that the caller holds, with the number of its attempt. */
public record ClaimedVerification(UUID id, int attempt) {}
