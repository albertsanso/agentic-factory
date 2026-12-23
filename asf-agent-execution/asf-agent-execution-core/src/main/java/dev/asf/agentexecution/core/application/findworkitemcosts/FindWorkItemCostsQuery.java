package dev.asf.agentexecution.core.application.findworkitemcosts;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a {@code Map} from {@code WorkItemId} to {@code Cost}, without the work items that have no run. */
public class FindWorkItemCostsQuery extends DomainQuery {

    private final Set<WorkItemId> workItemIds;

    public FindWorkItemCostsQuery(Collection<WorkItemId> workItemIds) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemIds = Set.copyOf(workItemIds);
    }

    public Set<WorkItemId> workItemIds() {
        return workItemIds;
    }
}
