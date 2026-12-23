package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;

/**
 * A person released a version of a role: new work gets it. {@code actor} is the authenticated user, and
 * {@code evaluated} says whether the version had passed an evaluation. The reason is content, so it is not here.
 */
public record AgentVersionReleased(String role, String version, String actor, boolean evaluated)
        implements DomainEvent {}
