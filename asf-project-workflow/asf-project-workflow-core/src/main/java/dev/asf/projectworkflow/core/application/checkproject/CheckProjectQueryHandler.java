package dev.asf.projectworkflow.core.application.checkproject;

import dev.asf.execution.api.SandboxException;
import dev.asf.projectworkflow.core.ProjectChecks;
import dev.asf.projectworkflow.core.ProjectFindings;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class CheckProjectQueryHandler extends DomainQueryHandler<CheckProjectQuery, ProjectFindings> {

    private final ProjectRepository projects;
    private final ProjectChecks checks;

    public CheckProjectQueryHandler(ProjectRepository projects, ProjectChecks checks) {
        this.projects = projects;
        this.checks = checks;
    }

    @Override
    public DomainQueryResponse<ProjectFindings> handle(CheckProjectQuery query) {
        try {
            return DomainQueryResponse.sucessResponse(existing(query)
                    .map(project -> checks.checkChange(project, query.proposed()))
                    .orElseGet(() -> checks.checkNew(query.key(), query.proposed())));
        } catch (SandboxException e) {
            return DomainQueryResponse.failResponse(null);
        }
    }

    private Optional<Project> existing(CheckProjectQuery query) {
        try {
            return query.existing() ? projects.find(new ProjectKey(query.key())) : Optional.empty();
        } catch (IllegalArgumentException | NullPointerException e) {
            return Optional.empty();
        }
    }
}
