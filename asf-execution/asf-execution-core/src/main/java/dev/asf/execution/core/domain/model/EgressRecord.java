package dev.asf.execution.core.domain.model;

import java.time.Instant;

/** What the proxy of a sandbox decided about one request. {@code sequence} counts from 1 per sandbox. */
public record EgressRecord(long sequence, Instant time, String host, int port, String decision, String reason) {}
