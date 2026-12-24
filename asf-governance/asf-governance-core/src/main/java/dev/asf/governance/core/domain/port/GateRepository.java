package dev.asf.governance.core.domain.port;

import dev.asf.governance.core.domain.model.Gate;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Every write also publishes the events that the gate recorded, in the same transaction. */
public interface GateRepository {

    /** Stores a new gate, unless one with its ID exists. */
    void insertIfAbsent(Gate gate);

    Optional<Gate> find(UUID id);

    /** Oldest first. */
    List<Gate> findOpen();

    /** Newest first. */
    List<Gate> findByWorkItem(WorkItemId workItemId);

    /** Those of the work items for which people requested changes at a gate about the change, at any time. */
    Set<WorkItemId> withChangesRequested(Collection<WorkItemId> workItemIds);

    /**
     * Loads, changes and stores the gate in one transaction, holding a lock on it. Decisions are only added.
     * Returns false if there is no such gate.
     */
    boolean update(UUID id, Consumer<Gate> change);
}
