package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;

/** A second person approved a version that waited for it: runs may use it. {@code actor} is the authenticated user. */
public record AgentVersionApproved(String role, String version, String actor) implements DomainEvent {}
