package dev.asf.changedelivery.core.application.findbranchchange;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * What the branch of the open pull request of a work item holds, commits of people included; answers with a
 * {@code BranchChange}, or without success if there is no open one. It reads from the platform and stores nothing.
 */
public class FindBranchChangeQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindBranchChangeQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
