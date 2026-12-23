package dev.asf.agentexecution.core.application.findspecifications;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with every version of the specification of a work item as {@code SpecificationDetails}, oldest first. */
public class FindSpecificationsQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindSpecificationsQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
