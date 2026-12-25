package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;

/**
 * A person declined a version that waited for approval: no run ever gets it. {@code actor} is the authenticated user. The
 * reason is content, so it is not here.
 */
public record AgentVersionDeclined(String role, String version, String actor) implements DomainEvent {}
