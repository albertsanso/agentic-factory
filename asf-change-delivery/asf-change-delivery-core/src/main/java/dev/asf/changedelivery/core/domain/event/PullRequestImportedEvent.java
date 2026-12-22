package dev.asf.changedelivery.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** The pull request of a review was imported and the agents can start. */
public class PullRequestImportedEvent extends DomainEvent {

    private final WorkItemId workItemId;

    private PullRequestImportedEvent(WorkItemId workItemId) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
    }

    public static PullRequestImportedEvent of(WorkItemId workItemId) {
        return new PullRequestImportedEvent(workItemId);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
