package dev.asf.agentexecution.core.application.findchanges;

import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@link RunChanges} of the last finished stage that had any, or fails. */
public class FindChangesQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindChangesQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
