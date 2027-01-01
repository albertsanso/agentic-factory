package dev.asf.governance.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** Published as {@code MergeReviewed}. */
public class MergeReviewedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final boolean defect;
    private final String actor;

    private MergeReviewedEvent(WorkItemId workItemId, boolean defect, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.defect = defect;
        this.actor = actor;
    }

    public static MergeReviewedEvent of(WorkItemId workItemId, boolean defect, String actor) {
        return new MergeReviewedEvent(workItemId, defect, actor);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public boolean defect() {
        return defect;
    }

    public String actor() {
        return actor;
    }
}
