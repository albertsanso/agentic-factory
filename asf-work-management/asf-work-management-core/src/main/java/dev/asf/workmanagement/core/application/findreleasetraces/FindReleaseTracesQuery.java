package dev.asf.workmanagement.core.application.findreleasetraces;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with one {@code ReleaseTrace} for each of these work items that exists, whoever may see them. */
public class FindReleaseTracesQuery extends DomainQuery {

    private final List<WorkItemId> workItemIds;

    public FindReleaseTracesQuery(Collection<WorkItemId> workItemIds) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemIds = List.copyOf(workItemIds);
    }

    public List<WorkItemId> workItemIds() {
        return workItemIds;
    }
}
