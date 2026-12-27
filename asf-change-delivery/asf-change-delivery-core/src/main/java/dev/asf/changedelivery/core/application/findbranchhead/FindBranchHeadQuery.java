package dev.asf.changedelivery.core.application.findbranchhead;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * The head of the branch of the open pull request of a work item, as last seen; answers with a {@code BranchHead}, or
 * without success if there is no open one. Asks nothing of the platform.
 */
public class FindBranchHeadQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindBranchHeadQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
