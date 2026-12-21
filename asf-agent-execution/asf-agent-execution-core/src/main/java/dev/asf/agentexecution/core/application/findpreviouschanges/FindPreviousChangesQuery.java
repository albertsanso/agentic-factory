package dev.asf.agentexecution.core.application.findpreviouschanges;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** The changes that the previous round of a stage left; answers with a {@code RunChanges} or null. */
public class FindPreviousChangesQuery extends DomainQuery {

    private final WorkItemId workItemId;
    private final String stage;
    private final RunId current;

    public FindPreviousChangesQuery(WorkItemId workItemId, String stage, RunId current) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.stage = stage;
        this.current = current;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }

    public RunId current() {
        return current;
    }
}
