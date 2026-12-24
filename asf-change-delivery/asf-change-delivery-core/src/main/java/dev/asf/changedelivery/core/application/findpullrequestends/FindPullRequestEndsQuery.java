package dev.asf.changedelivery.core.application.findpullrequestends;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code PullRequestEnd} of each of these work items that has a change set. */
public class FindPullRequestEndsQuery extends DomainQuery {

    private final Set<WorkItemId> workItemIds;

    public FindPullRequestEndsQuery(Collection<WorkItemId> workItemIds) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemIds = Set.copyOf(workItemIds);
    }

    public Set<WorkItemId> workItemIds() {
        return workItemIds;
    }
}
