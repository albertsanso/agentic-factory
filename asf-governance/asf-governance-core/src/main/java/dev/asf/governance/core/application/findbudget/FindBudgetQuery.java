package dev.asf.governance.core.application.findbudget;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a {@code BudgetView}, or fails if there is no such work item. */
public class FindBudgetQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindBudgetQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
