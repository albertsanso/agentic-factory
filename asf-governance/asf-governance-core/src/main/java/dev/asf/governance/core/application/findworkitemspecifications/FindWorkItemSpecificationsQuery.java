package dev.asf.governance.core.application.findworkitemspecifications;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with every {@code SpecificationVersion} of a work item, oldest first, or fails if there is no such one. */
public class FindWorkItemSpecificationsQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindWorkItemSpecificationsQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
