package dev.asf.workmanagement.core.domain.port;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.IssueLink;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/** Every write also publishes the events that the work item recorded, in the same transaction. */
public interface WorkItemRepository {

    /** Stores the intent and its work item in one transaction. */
    void create(Intent intent, WorkItem workItem);

    /** As {@link #create}, with {@code alongside} in the same transaction: if it fails, nothing is stored. */
    void create(Intent intent, WorkItem workItem, Runnable alongside);

    Optional<WorkItem> find(WorkItemId id);

    /** Who submitted the intent {@code intentId}. */
    Optional<String> findRequester(UUID intentId);

    /** The issue that asked for the work of the intent {@code intentId}, if one did. */
    default Optional<IssueLink> findIssue(UUID intentId) {
        return Optional.empty();
    }

    /** Loads, changes and stores the work item in one transaction, holding a lock on it. Returns false if there is none. */
    boolean update(WorkItemId id, Consumer<WorkItem> change);
}
