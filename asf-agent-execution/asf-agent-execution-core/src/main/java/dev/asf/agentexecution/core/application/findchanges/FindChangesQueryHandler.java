package dev.asf.agentexecution.core.application.findchanges;

import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindChangesQueryHandler extends DomainQueryHandler<FindChangesQuery, RunChanges> {

    private final RunRepository repository;

    public FindChangesQueryHandler(RunRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainQueryResponse<RunChanges> handle(FindChangesQuery query) {
        return repository
                .changes(query.workItemId())
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
