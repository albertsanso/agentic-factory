package dev.asf.workmanagement.core.application.findworkitembrief;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code WorkItemBrief} of a work item of a campaign, and fails for any other. */
public class FindWorkItemBriefQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindWorkItemBriefQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
