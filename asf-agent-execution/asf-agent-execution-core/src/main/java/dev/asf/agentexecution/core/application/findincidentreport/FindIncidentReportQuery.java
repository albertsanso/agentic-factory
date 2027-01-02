package dev.asf.agentexecution.core.application.findincidentreport;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the latest {@code IncidentReportDetails} of a work item, or null if no run wrote one. */
public class FindIncidentReportQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindIncidentReportQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
