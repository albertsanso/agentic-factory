package dev.asf.changedelivery.core.application.findworkitemrelease;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the release that holds the work item, and fails if none does. */
public class FindWorkItemReleaseQuery extends DomainQuery {

    private final String project;
    private final WorkItemId workItemId;

    public FindWorkItemReleaseQuery(String project, WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.workItemId = workItemId;
    }

    public String project() {
        return project;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
