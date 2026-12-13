package dev.asf.workmanagement.core.application.findworkitem;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.WorkItemDetails;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with {@link WorkItemDetails}, or fails if there is no such work item. */
public class FindWorkItemQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindWorkItemQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
