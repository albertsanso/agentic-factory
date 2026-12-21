package dev.asf.quality.core.application.findverifications;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** All verifications of a work item, oldest first; fails if there is no such work item. */
public class FindVerificationsQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindVerificationsQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
