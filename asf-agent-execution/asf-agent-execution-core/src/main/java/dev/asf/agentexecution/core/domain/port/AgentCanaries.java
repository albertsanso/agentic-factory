package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.CanaryFigures;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The canaries of agent versions, those that ended included. */
public interface AgentCanaries {

    /** The one that runs for the role. There is at most one. */
    Optional<AgentCanary> running(String role);

    /** Those that run, for any role. */
    List<AgentCanary> running();

    Optional<AgentCanary> find(UUID id);

    /** The canaries of the role, newest first. */
    List<AgentCanary> history(String role);

    /**
     * Stores a new canary and publishes its events in one transaction. Returns false, having stored nothing, if one runs
     * for the role already.
     */
    boolean add(AgentCanary canary);

    /**
     * Stores how the canary ended and publishes its events in one transaction. Returns false, having stored nothing, if
     * it had ended already.
     */
    boolean end(AgentCanary canary);

    /** What the work of the canary came to so far. */
    CanaryFigures figures(UUID id);
}
