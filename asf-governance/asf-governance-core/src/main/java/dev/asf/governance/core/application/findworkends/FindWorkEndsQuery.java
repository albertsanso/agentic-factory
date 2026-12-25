package dev.asf.governance.core.application.findworkends;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code WorkEnd}s of these work items, without those that have not ended. */
public class FindWorkEndsQuery extends DomainQuery {

    private final Set<WorkItemId> workItemIds;

    public FindWorkEndsQuery(Collection<WorkItemId> workItemIds) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemIds = Set.copyOf(workItemIds);
    }

    public Set<WorkItemId> workItemIds() {
        return workItemIds;
    }
}
