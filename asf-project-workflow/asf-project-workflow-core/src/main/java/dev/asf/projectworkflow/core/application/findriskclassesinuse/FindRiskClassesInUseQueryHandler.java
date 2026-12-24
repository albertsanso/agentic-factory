package dev.asf.projectworkflow.core.application.findriskclassesinuse;

import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import java.util.Set;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindRiskClassesInUseQueryHandler extends DomainQueryHandler<FindRiskClassesInUseQuery, Set<String>> {

    private final ProjectRepository projects;

    public FindRiskClassesInUseQueryHandler(ProjectRepository projects) {
        this.projects = projects;
    }

    @Override
    public DomainQueryResponse<Set<String>> handle(FindRiskClassesInUseQuery query) {
        return DomainQueryResponse.sucessResponse(projects.all().stream()
                .map(project -> project.settings().riskClass())
                .collect(Collectors.toUnmodifiableSet()));
    }
}
