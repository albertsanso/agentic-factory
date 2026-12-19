package dev.asf.agentexecution.core.application.findrunhistory;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a {@code RunHistoryReport}; a work item without runs has an empty one. */
public class FindRunHistoryQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindRunHistoryQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
