package dev.asf.agentexecution.core.application.findimportedchanges;

import dev.asf.agentexecution.core.StageReports;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindImportedChangesQueryHandler extends DomainQueryHandler<FindImportedChangesQuery, RunChanges> {

    private final StageReports reports;

    public FindImportedChangesQueryHandler(StageReports reports) {
        this.reports = reports;
    }

    @Override
    public DomainQueryResponse<RunChanges> handle(FindImportedChangesQuery query) {
        return DomainQueryResponse.sucessResponse(reports.importedChanges(query.workItemId()).orElse(null));
    }
}
