package dev.asf.execution.core.application.findrepositories;

import dev.asf.execution.core.SandboxService;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindRepositoriesQueryHandler extends DomainQueryHandler<FindRepositoriesQuery, List<String>> {

    private final SandboxService sandboxes;

    public FindRepositoriesQueryHandler(SandboxService sandboxes) {
        this.sandboxes = sandboxes;
    }

    @Override
    public DomainQueryResponse<List<String>> handle(FindRepositoriesQuery query) {
        return DomainQueryResponse.sucessResponse(sandboxes.repositoryNames());
    }
}
