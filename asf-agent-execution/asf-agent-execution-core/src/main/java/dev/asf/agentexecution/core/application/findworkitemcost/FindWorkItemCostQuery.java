package dev.asf.agentexecution.core.application.findworkitemcost;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a {@code Cost}. A work item without runs cost nothing. */
public class FindWorkItemCostQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindWorkItemCostQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
