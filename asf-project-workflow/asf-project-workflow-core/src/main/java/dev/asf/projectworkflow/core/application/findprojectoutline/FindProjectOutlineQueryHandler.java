package dev.asf.projectworkflow.core.application.findprojectoutline;

import dev.asf.projectworkflow.core.ProjectOutline;
import dev.asf.projectworkflow.core.WorkflowCatalogue;
import dev.asf.projectworkflow.core.domain.model.WorkKind;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindProjectOutlineQueryHandler extends DomainQueryHandler<FindProjectOutlineQuery, ProjectOutline> {

    private final ProjectRepository projects;
    private final WorkflowCatalogue catalogue;

    public FindProjectOutlineQueryHandler(ProjectRepository projects, WorkflowCatalogue catalogue) {
        this.projects = projects;
        this.catalogue = catalogue;
    }

    @Override
    public DomainQueryResponse<ProjectOutline> handle(FindProjectOutlineQuery query) {
        if (query.key().isDefault()) {
            return DomainQueryResponse.sucessResponse(
                    ProjectOutline.ofDefault(catalogue.current(WorkKind.INTENT).orElseThrow()));
        }
        return projects.find(query.key())
                .map(ProjectOutline::of)
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
