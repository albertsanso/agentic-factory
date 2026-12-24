package dev.asf.projectworkflow.core.application.findprojectofrepository;

import dev.asf.projectworkflow.core.ProjectOutline;
import dev.asf.projectworkflow.core.WorkflowCatalogue;
import dev.asf.projectworkflow.core.domain.model.WorkKind;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindProjectOfRepositoryQueryHandler extends DomainQueryHandler<FindProjectOfRepositoryQuery, ProjectOutline> {

    private final ProjectRepository projects;
    private final WorkflowCatalogue catalogue;
    private final WorkflowDefinitionRepository published;

    public FindProjectOfRepositoryQueryHandler(
            ProjectRepository projects, WorkflowCatalogue catalogue, WorkflowDefinitionRepository published) {
        this.projects = projects;
        this.catalogue = catalogue;
        this.published = published;
    }

    @Override
    public DomainQueryResponse<ProjectOutline> handle(FindProjectOfRepositoryQuery query) {
        return DomainQueryResponse.sucessResponse(projects.findByRepository(query.repository())
                .map(project -> ProjectOutline.of(project, published.find(project.settings().workflow())))
                .orElseGet(() ->
                        ProjectOutline.ofDefault(catalogue.current(WorkKind.INTENT).orElseThrow())));
    }
}
