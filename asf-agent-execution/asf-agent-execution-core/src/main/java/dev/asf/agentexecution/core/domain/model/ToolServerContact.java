package dev.asf.agentexecution.core.domain.model;

import java.time.Instant;

/** When a server last listed its tools, null if never, and what was wrong at the last look, null if nothing. */
public record ToolServerContact(String server, Instant lastContact, String problem) {}
