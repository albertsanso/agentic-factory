package dev.asf.agentexecution.core.application.findagentreports;

import dev.asf.agentexecution.core.ReportDetails;
import dev.asf.agentexecution.core.StageReports;
import dev.asf.workmanagement.api.WorkItemApi;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindAgentReportsQueryHandler extends DomainQueryHandler<FindAgentReportsQuery, List<ReportDetails>> {

    private final StageReports reports;

    private final WorkItemApi workItems;

    public FindAgentReportsQueryHandler(StageReports reports, WorkItemApi workItems) {
        this.reports = reports;
        this.workItems = workItems;
    }

    @Override
    public DomainQueryResponse<List<ReportDetails>> handle(FindAgentReportsQuery query) {
        if (workItems.find(query.workItemId()).isEmpty()) {
            return DomainQueryResponse.failResponse(null);
        }
        return DomainQueryResponse.sucessResponse(reports.agentReports(query.workItemId()));
    }
}
