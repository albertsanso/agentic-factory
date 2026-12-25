package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.CanaryFigures;
import dev.asf.agentexecution.core.domain.model.RoleWork;
import dev.asf.agentexecution.core.domain.model.VersionCost;
import java.time.Instant;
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

    /**
     * Notes that a running canary has enough work items to be judged. What was noted before stays, and nothing is noted
     * for one that has ended.
     */
    void ready(UUID id, Instant at);

    /** The canaries of any role that fell back at or after {@code from}. */
    List<AgentCanary> fellBackSince(Instant from);

    /**
     * What the work of the canary came to so far. A run counts if it ended with a result, or failed through the agent's
     * own fault and not with a question to people. The three below count the same way.
     */
    CanaryFigures figures(UUID id);

    /**
     * What the counted runs cost that were requested at or after {@code from}, in the work items that use this version of
     * the role, whether a canary gave it to them or a release.
     */
    VersionCost cost(String role, AgentVersionNumber version, Instant from);

    /** Each work item that got its version from the canary, those without a counted run included. */
    List<RoleWork> work(UUID canary);

    /**
     * Each work item of one of the repositories that uses this version of the role and whose first run of it was
     * requested at or after {@code from} and before {@code until}, those without a counted run included.
     */
    List<RoleWork> work(
            String role, AgentVersionNumber version, List<String> repositories, Instant from, Instant until);
}
