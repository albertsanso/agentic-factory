package dev.asf.agentexecution.core.application.findstageresults;

import dev.asf.agentexecution.core.StageReports;
import dev.asf.agentexecution.core.StageResultsReport;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** The reports and changes come from the artifact store; only the risk claim is still the run's own. */
public class FindStageResultsQueryHandler extends DomainQueryHandler<FindStageResultsQuery, StageResultsReport> {

    private final RunRepository repository;
    private final StageReports reports;

    public FindStageResultsQueryHandler(RunRepository repository, StageReports reports) {
        this.repository = repository;
        this.reports = reports;
    }

    @Override
    public DomainQueryResponse<StageResultsReport> handle(FindStageResultsQuery query) {
        return DomainQueryResponse.sucessResponse(new StageResultsReport(
                reports.changes(query.workItemId()),
                reports.reports(query.workItemId()),
                repository.highestRiskClaim(query.workItemId())));
    }
}
