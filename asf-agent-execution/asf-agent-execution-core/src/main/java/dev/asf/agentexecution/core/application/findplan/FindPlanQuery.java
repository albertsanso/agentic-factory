package dev.asf.agentexecution.core.application.findplan;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the latest plan of a work item, if there is one. */
public class FindPlanQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindPlanQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
