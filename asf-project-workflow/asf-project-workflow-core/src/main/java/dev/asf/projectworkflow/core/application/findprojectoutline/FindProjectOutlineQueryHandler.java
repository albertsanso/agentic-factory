package dev.asf.projectworkflow.core.application.findprojectoutline;

import dev.asf.projectworkflow.core.ProjectOutline;
import dev.asf.projectworkflow.core.WorkflowCatalogue;
import dev.asf.projectworkflow.core.domain.model.WorkKind;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindProjectOutlineQueryHandler extends DomainQueryHandler<FindProjectOutlineQuery, ProjectOutline> {

    private final ProjectRepository projects;
    private final WorkflowCatalogue catalogue;
    private final WorkflowDefinitionRepository published;

    public FindProjectOutlineQueryHandler(
            ProjectRepository projects, WorkflowCatalogue catalogue, WorkflowDefinitionRepository published) {
        this.projects = projects;
        this.catalogue = catalogue;
        this.published = published;
    }

    @Override
    public DomainQueryResponse<ProjectOutline> handle(FindProjectOutlineQuery query) {
        if (query.key().isDefault()) {
            return DomainQueryResponse.sucessResponse(
                    ProjectOutline.ofDefault(catalogue.current(WorkKind.INTENT).orElseThrow()));
        }
        return projects.find(query.key())
                .map(project -> ProjectOutline.of(project, published.find(project.settings().workflow())))
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
