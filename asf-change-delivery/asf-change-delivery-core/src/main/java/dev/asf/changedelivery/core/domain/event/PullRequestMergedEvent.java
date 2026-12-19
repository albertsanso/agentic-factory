package dev.asf.changedelivery.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** People merged the pull request. */
public class PullRequestMergedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final String mergeCommit;
    private final String mergedBy;

    private PullRequestMergedEvent(WorkItemId workItemId, String mergeCommit, String mergedBy) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.mergeCommit = mergeCommit;
        this.mergedBy = mergedBy;
    }

    public static PullRequestMergedEvent of(WorkItemId workItemId, String mergeCommit, String mergedBy) {
        return new PullRequestMergedEvent(workItemId, mergeCommit, mergedBy);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String mergeCommit() {
        return mergeCommit;
    }

    /** The login of the account that merged, or null if the platform named none. */
    public String mergedBy() {
        return mergedBy;
    }
}
