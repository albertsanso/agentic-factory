package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;

/** A person withdrew the approval of the definition with this digest. */
public record ExternalToolWithdrawn(String tool, String digest, String actor) implements DomainEvent {}
