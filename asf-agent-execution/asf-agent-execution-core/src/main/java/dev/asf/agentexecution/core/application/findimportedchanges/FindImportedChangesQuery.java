package dev.asf.agentexecution.core.application.findimportedchanges;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** The changes that delivery imported last; answers with a {@code RunChanges} or null. */
public class FindImportedChangesQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindImportedChangesQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
