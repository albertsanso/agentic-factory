package dev.asf.agentexecution.core.application.findstageresults;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@link dev.asf.agentexecution.core.StageResultsReport} of a work item. */
public class FindStageResultsQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindStageResultsQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
