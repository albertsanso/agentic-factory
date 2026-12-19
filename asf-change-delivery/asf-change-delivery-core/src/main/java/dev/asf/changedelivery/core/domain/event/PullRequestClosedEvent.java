package dev.asf.changedelivery.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** People closed the pull request without merging it. */
public class PullRequestClosedEvent extends DomainEvent {

    private final WorkItemId workItemId;

    private PullRequestClosedEvent(WorkItemId workItemId) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
    }

    public static PullRequestClosedEvent of(WorkItemId workItemId) {
        return new PullRequestClosedEvent(workItemId);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
