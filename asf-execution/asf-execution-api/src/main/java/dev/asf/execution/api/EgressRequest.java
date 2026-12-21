package dev.asf.execution.api;

import java.time.Instant;

/**
 * A request that tried to leave a sandbox through its proxy. {@code sequence} counts from 1 per sandbox;
 * {@code decision} is {@code ALLOWED} or {@code REFUSED}; {@code reason} says why.
 */
public record EgressRequest(long sequence, Instant time, String host, int port, String decision, String reason) {}
