package dev.asf.agentexecution.core.application.findagentreports;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with the {@code ReportDetails} of a work item, the latest of each stage; fails if there is no such work item.
 */
public class FindAgentReportsQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindAgentReportsQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
