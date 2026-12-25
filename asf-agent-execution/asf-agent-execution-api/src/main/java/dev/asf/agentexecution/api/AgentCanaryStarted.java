package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.UUID;

/**
 * A person gave a version the new work of some repositories, while other work keeps the released one. {@code actor} is
 * the authenticated user, and {@code evaluated} says whether the version had passed an evaluation. The reason is
 * content, so it is not here.
 */
public record AgentCanaryStarted(UUID canaryId, String role, String version, String actor, boolean evaluated)
        implements DomainEvent {}
