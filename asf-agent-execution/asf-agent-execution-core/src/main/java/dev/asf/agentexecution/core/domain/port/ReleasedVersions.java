package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.AgentRelease;
import java.util.List;
import java.util.Optional;

/** The releases of agent versions. They are only ever added. */
public interface ReleasedVersions {

    /** The release that holds for the role. */
    Optional<AgentRelease> latest(String role);

    /** The releases of the role, oldest first. */
    List<AgentRelease> history(String role);

    /**
     * Stores the release and publishes its events in one transaction. Returns false, having stored nothing, if
     * the role has a release with that sequence already: another came first.
     */
    boolean add(AgentRelease release);

    /**
     * As {@link #add(AgentRelease)}, for the release of the version of a canary: stores in the same transaction that
     * {@code canary} ended. Returns false, having stored neither, also if the canary had ended already.
     */
    boolean add(AgentRelease release, AgentCanary canary);
}
