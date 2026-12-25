package dev.asf.agentexecution.api;

import java.util.Optional;

/** Which versions of agents there are, and which one new work gets; for quality. */
public interface AgentReleases {

    /** The released version of the role, or empty for a role that has none. */
    Optional<String> released(String role);

    /**
     * Why no run may use the version, those of evaluations included, or empty if runs may: it is not published, waits for
     * the approval of a second person, or was declined.
     */
    Optional<String> whyNotUsable(String role, String version);
}
