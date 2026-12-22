package dev.asf.agentexecution.core.application.findagentreports;

import dev.asf.agentexecution.core.ReportDetails;
import dev.asf.agentexecution.core.StageReports;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindAgentReportsQueryHandler extends DomainQueryHandler<FindAgentReportsQuery, List<ReportDetails>> {

    private final StageReports reports;

    public FindAgentReportsQueryHandler(StageReports reports) {
        this.reports = reports;
    }

    @Override
    public DomainQueryResponse<List<ReportDetails>> handle(FindAgentReportsQuery query) {
        return DomainQueryResponse.sucessResponse(reports.agentReports(query.workItemId()));
    }
}
