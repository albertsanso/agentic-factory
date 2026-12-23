package dev.asf.agentexecution.api;

import java.util.Optional;

/** Which versions of agents there are, and which one new work gets; for quality. */
public interface AgentReleases {

    /** The released version of the role, or empty for a role that has none. */
    Optional<String> released(String role);

    boolean published(String role, String version);
}
