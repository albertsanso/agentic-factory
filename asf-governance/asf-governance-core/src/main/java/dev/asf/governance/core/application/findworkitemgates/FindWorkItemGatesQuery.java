package dev.asf.governance.core.application.findworkitemgates;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code GateDetails} of all gates of a work item, newest first. */
public class FindWorkItemGatesQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindWorkItemGatesQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
