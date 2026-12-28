package dev.asf.orchestrator.core.application.walkworkflow;

import dev.asf.orchestrator.core.WorkflowWalk;
import dev.asf.orchestrator.core.domain.model.WalkReport;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class WalkWorkflowQueryHandler extends DomainQueryHandler<WalkWorkflowQuery, WalkReport> {

    @Override
    public DomainQueryResponse<WalkReport> handle(WalkWorkflowQuery query) {
        return DomainQueryResponse.sucessResponse(
                new WorkflowWalk(query.workflow(), query.keeping(), query.demands()).walk());
    }
}
