package dev.asf.workmanagement.core.application.findrepositories;

import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.projectworkflow.api.Projects;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindRepositoriesQueryHandler extends DomainQueryHandler<FindRepositoriesQuery, List<String>> {

    private final SandboxApi sandboxes;
    private final Projects projects;

    public FindRepositoriesQueryHandler(SandboxApi sandboxes, Projects projects) {
        this.sandboxes = sandboxes;
        this.projects = projects;
    }

    @Override
    public DomainQueryResponse<List<String>> handle(FindRepositoriesQuery query) {
        try {
            var access = projects.accessOf(query.user());
            return DomainQueryResponse.sucessResponse(sandboxes.repositories().stream()
                    .filter(repository ->
                            access.every() || access.allows(projects.ofRepository(repository).key()))
                    .toList());
        } catch (SandboxException e) {
            return DomainQueryResponse.failResponse(null);
        }
    }
}
