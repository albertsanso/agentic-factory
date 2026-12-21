package dev.asf.agentexecution.core.application.findpreviouschanges;

import dev.asf.agentexecution.core.StageReports;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindPreviousChangesQueryHandler extends DomainQueryHandler<FindPreviousChangesQuery, RunChanges> {

    private final StageReports reports;

    public FindPreviousChangesQueryHandler(StageReports reports) {
        this.reports = reports;
    }

    @Override
    public DomainQueryResponse<RunChanges> handle(FindPreviousChangesQuery query) {
        return DomainQueryResponse.sucessResponse(
                reports.previousChanges(query.workItemId(), query.stage(), query.current()).orElse(null));
    }
}
