package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.domain.model.AgentPin;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

public interface AgentPinRepository {

    Optional<AgentPin> find(WorkItemId workItemId, String role);

    /**
     * Stores the pin unless the work item has one for the role, and calls {@code action} with the pin that holds,
     * all in one transaction.
     */
    void pin(AgentPin pin, Consumer<AgentPin> action);

    /** The pins of a work item, ordered by role. */
    List<AgentPin> of(WorkItemId workItemId);
}
