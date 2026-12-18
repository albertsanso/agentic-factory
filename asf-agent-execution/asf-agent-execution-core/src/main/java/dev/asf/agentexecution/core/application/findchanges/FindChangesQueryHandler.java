package dev.asf.agentexecution.core.application.findchanges;

import dev.asf.agentexecution.core.StageReports;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindChangesQueryHandler extends DomainQueryHandler<FindChangesQuery, RunChanges> {

    private final StageReports reports;

    public FindChangesQueryHandler(StageReports reports) {
        this.reports = reports;
    }

    @Override
    public DomainQueryResponse<RunChanges> handle(FindChangesQuery query) {
        return reports.changes(query.workItemId())
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
