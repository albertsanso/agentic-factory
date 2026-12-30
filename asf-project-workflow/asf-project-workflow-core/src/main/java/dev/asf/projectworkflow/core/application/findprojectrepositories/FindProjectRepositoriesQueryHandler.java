package dev.asf.projectworkflow.core.application.findprojectrepositories;

import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import java.util.Set;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindProjectRepositoriesQueryHandler
        extends DomainQueryHandler<FindProjectRepositoriesQuery, Set<String>> {

    private final ProjectRepository projects;

    public FindProjectRepositoriesQueryHandler(ProjectRepository projects) {
        this.projects = projects;
    }

    @Override
    public DomainQueryResponse<Set<String>> handle(FindProjectRepositoriesQuery query) {
        return DomainQueryResponse.sucessResponse(projects.find(query.key())
                .map(project -> Set.copyOf(project.settings().repositories()))
                .orElse(Set.of()));
    }
}
