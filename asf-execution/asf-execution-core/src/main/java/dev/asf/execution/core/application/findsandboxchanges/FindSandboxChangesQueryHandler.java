package dev.asf.execution.core.application.findsandboxchanges;

import dev.asf.execution.core.SandboxService;
import dev.asf.execution.core.domain.model.Changes;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindSandboxChangesQueryHandler extends DomainQueryHandler<FindSandboxChangesQuery, Changes> {

    private final SandboxService sandboxes;

    public FindSandboxChangesQueryHandler(SandboxService sandboxes) {
        this.sandboxes = sandboxes;
    }

    @Override
    public DomainQueryResponse<Changes> handle(FindSandboxChangesQuery query) {
        return sandboxes
                .changes(query.key())
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
