package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;

/**
 * A work item is blocked and needs a person. {@code reason} is where it got stuck: {@code stage},
 * {@code delivery} or {@code checks}. The words of why are on the work item. {@code roundsUsedBy} are the agent roles
 * that took part in the rework rounds if it is blocked because these are used up. It is null for any other reason, and
 * in events of releases that did not record it.
 */
public record WorkItemBlocked(WorkItemId workItemId, String repository, String reason, List<String> roundsUsedBy)
        implements DomainEvent {

    public WorkItemBlocked {
        roundsUsedBy = roundsUsedBy == null || roundsUsedBy.isEmpty() ? null : List.copyOf(roundsUsedBy);
    }
}
