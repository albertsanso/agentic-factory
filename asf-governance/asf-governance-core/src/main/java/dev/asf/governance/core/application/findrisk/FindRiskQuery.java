package dev.asf.governance.core.application.findrisk;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the latest {@code RiskAssessment} of a work item, or fails if it has none. */
public class FindRiskQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindRiskQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
