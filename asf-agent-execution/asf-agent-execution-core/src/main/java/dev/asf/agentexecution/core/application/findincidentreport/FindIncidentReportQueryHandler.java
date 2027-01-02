package dev.asf.agentexecution.core.application.findincidentreport;

import dev.asf.agentexecution.core.IncidentReportDetails;
import dev.asf.agentexecution.core.IncidentReports;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindIncidentReportQueryHandler
        extends DomainQueryHandler<FindIncidentReportQuery, IncidentReportDetails> {

    private final IncidentReports reports;

    public FindIncidentReportQueryHandler(IncidentReports reports) {
        this.reports = reports;
    }

    @Override
    public DomainQueryResponse<IncidentReportDetails> handle(FindIncidentReportQuery query) {
        return DomainQueryResponse.sucessResponse(reports.latest(query.workItemId()).orElse(null));
    }
}
