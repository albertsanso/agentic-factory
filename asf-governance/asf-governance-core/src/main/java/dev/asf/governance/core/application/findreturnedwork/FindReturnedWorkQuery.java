package dev.asf.governance.core.application.findreturnedwork;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with those of the work items for which people requested changes at a gate about the change. */
public class FindReturnedWorkQuery extends DomainQuery {

    private final Set<WorkItemId> workItemIds;

    public FindReturnedWorkQuery(Collection<WorkItemId> workItemIds) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemIds = Set.copyOf(workItemIds);
    }

    public Set<WorkItemId> workItemIds() {
        return workItemIds;
    }
}
