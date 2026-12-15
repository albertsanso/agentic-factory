package dev.asf.changedelivery.core.application.findpullrequest;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code PullRequestDetails} of a work item, or fails before delivery was requested. */
public class FindPullRequestQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindPullRequestQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
