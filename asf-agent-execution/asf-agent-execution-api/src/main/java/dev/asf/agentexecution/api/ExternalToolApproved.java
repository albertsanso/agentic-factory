package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;

/** A security approver approved the definition with this digest. */
public record ExternalToolApproved(String tool, String digest, String actor) implements DomainEvent {}
