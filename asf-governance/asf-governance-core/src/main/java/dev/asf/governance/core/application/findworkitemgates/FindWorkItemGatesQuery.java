package dev.asf.governance.core.application.findworkitemgates;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code GateDetails} of all gates of a work item, newest first. */
public class FindWorkItemGatesQuery extends DomainQuery {

    private final WorkItemId workItemId;
    private final String user;

    public FindWorkItemGatesQuery(WorkItemId workItemId, String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.user = user;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    /** Who asks: the details say whether they can decide. */
    public String user() {
        return user;
    }
}
