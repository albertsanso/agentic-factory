package dev.asf.workmanagement.core.application.findworkitemprogress;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a {@code WorkItemProgress}, or fails if there is no such work item. */
public class FindWorkItemProgressQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindWorkItemProgressQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
