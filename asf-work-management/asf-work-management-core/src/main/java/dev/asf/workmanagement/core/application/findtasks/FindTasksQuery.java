package dev.asf.workmanagement.core.application.findtasks;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the tasks of a work item in the order of its plan, none without a plan. Fails if there is no such work item. */
public class FindTasksQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindTasksQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
