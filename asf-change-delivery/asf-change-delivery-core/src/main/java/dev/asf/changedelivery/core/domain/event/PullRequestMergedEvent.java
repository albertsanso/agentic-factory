package dev.asf.changedelivery.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** People merged the pull request. */
public class PullRequestMergedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final String mergeCommit;

    private PullRequestMergedEvent(WorkItemId workItemId, String mergeCommit) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.mergeCommit = mergeCommit;
    }

    public static PullRequestMergedEvent of(WorkItemId workItemId, String mergeCommit) {
        return new PullRequestMergedEvent(workItemId, mergeCommit);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String mergeCommit() {
        return mergeCommit;
    }
}
