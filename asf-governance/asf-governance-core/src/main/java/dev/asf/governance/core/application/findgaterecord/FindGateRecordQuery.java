package dev.asf.governance.core.application.findgaterecord;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code GateHistory} of a work item, or fails if it has neither an assessment nor a decision. */
public class FindGateRecordQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindGateRecordQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
