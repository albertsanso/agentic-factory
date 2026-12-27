package dev.asf.governance.core.application.findopengate;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** The gate of a work item that waits; answers with an {@code OpenGate}, or without success if none does. */
public class FindOpenGateQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindOpenGateQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
