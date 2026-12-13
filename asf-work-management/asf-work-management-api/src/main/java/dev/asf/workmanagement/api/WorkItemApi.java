package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;

/** Transitions are idempotent: repeating one leaves the work item unchanged. */
public interface WorkItemApi {

    Optional<WorkItemView> find(WorkItemId id);

    void enterStage(WorkItemId id, String stage);

    void complete(WorkItemId id);

    void block(WorkItemId id, String reason);
}
