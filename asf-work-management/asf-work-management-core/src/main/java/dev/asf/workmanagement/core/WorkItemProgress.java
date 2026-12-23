package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.WorkItemAction;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * A work item with its position in its own workflow version and what the state allows a person to do now, whoever
 * asks. {@code stages} is empty if that version was never published here.
 */
public record WorkItemProgress(
        WorkItemDetails workItem,
        Instant receivedAt,
        WorkItemKind kind,
        Set<WorkItemAction> actions,
        List<StagePosition> stages) {}
