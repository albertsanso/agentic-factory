package dev.asf.agentexecution.core.application.findcontextpacks;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code RecordedContextPack}s of a work item. */
public class FindContextPacksQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindContextPacksQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
