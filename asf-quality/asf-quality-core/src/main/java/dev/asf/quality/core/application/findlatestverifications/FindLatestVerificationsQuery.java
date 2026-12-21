package dev.asf.quality.core.application.findlatestverifications;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** The latest verification with a result of each stage, in the order in which they were requested. */
public class FindLatestVerificationsQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindLatestVerificationsQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
