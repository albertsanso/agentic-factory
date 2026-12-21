package dev.asf.agentexecution.api;

import java.time.Instant;

/**
 * A request that tried to leave the sandbox of a run through its proxy. {@code sequence} counts from 1 per sandbox;
 * {@code decision} is {@code ALLOWED} or {@code REFUSED}, {@code reason} says why.
 */
public record EgressRequestReport(long sequence, Instant time, String host, int port, String decision, String reason) {}
