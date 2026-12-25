package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.List;

/**
 * A person published a version of a role that is based on another one. {@code changedSettings} are the names of what
 * differs, {@code waiting} says whether a second person has to approve it before any run gets it, and {@code actor} is
 * the authenticated user. The prompt and the reason are content, so they are not here.
 */
public record AgentVersionPublished(
        String role, String version, String base, List<String> changedSettings, boolean waiting, String actor)
        implements DomainEvent {}
