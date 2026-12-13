package dev.asf.workmanagement.core.application.findrepositories;

import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindRepositoriesQueryHandler extends DomainQueryHandler<FindRepositoriesQuery, List<String>> {

    private final SandboxApi sandboxes;

    public FindRepositoriesQueryHandler(SandboxApi sandboxes) {
        this.sandboxes = sandboxes;
    }

    @Override
    public DomainQueryResponse<List<String>> handle(FindRepositoriesQuery query) {
        try {
            return DomainQueryResponse.sucessResponse(sandboxes.repositories());
        } catch (SandboxException e) {
            return DomainQueryResponse.failResponse(null);
        }
    }
}
