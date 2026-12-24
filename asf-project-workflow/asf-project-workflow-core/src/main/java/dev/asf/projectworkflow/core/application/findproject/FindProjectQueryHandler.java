package dev.asf.projectworkflow.core.application.findproject;

import dev.asf.projectworkflow.core.ProjectAccessPolicy;
import dev.asf.projectworkflow.core.ProjectDetails;
import dev.asf.projectworkflow.core.ProjectReader;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindProjectQueryHandler extends DomainQueryHandler<FindProjectQuery, ProjectDetails> {

    private final ProjectRepository projects;
    private final ProjectAccessPolicy access;
    private final ProjectReader reader;

    public FindProjectQueryHandler(ProjectRepository projects, ProjectAccessPolicy access, ProjectReader reader) {
        this.projects = projects;
        this.access = access;
        this.reader = reader;
    }

    @Override
    public DomainQueryResponse<ProjectDetails> handle(FindProjectQuery query) {
        return find(query.key())
                .filter(project -> access.accessOf(query.user()).allows(project.key()))
                .map(reader::read)
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }

    private Optional<Project> find(String key) {
        try {
            return projects.find(new ProjectKey(key));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
