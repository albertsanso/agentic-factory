package dev.asf.agentexecution.core.application.findusage;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with a {@code UsageReport}. Runs do not know which work items exist, so an unknown one has an empty
 * report.
 */
public class FindUsageQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindUsageQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
