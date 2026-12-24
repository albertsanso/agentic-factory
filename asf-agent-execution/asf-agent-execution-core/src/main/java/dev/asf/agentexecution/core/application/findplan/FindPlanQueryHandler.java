package dev.asf.agentexecution.core.application.findplan;

import dev.asf.agentexecution.core.PlanDetails;
import dev.asf.agentexecution.core.StageReports;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindPlanQueryHandler extends DomainQueryHandler<FindPlanQuery, Optional<PlanDetails>> {

    private final StageReports reports;

    public FindPlanQueryHandler(StageReports reports) {
        this.reports = reports;
    }

    @Override
    public DomainQueryResponse<Optional<PlanDetails>> handle(FindPlanQuery query) {
        return DomainQueryResponse.sucessResponse(reports.plan(query.workItemId()));
    }
}
