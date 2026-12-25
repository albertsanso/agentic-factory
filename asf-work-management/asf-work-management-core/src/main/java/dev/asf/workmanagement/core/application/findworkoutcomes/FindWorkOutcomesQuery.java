package dev.asf.workmanagement.core.application.findworkoutcomes;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with one {@code WorkResult} for each of these work items, whoever may see them. */
public class FindWorkOutcomesQuery extends DomainQuery {

    private final Set<WorkItemId> workItemIds;

    public FindWorkOutcomesQuery(Collection<WorkItemId> workItemIds) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemIds = Set.copyOf(workItemIds);
    }

    public Set<WorkItemId> workItemIds() {
        return workItemIds;
    }
}
