package dev.asf.projectworkflow.core.application.findcurrentworkflow;

import dev.asf.projectworkflow.core.WorkflowCatalogue;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindCurrentWorkflowQueryHandler
        extends DomainQueryHandler<FindCurrentWorkflowQuery, WorkflowDefinition> {

    private final WorkflowCatalogue catalogue;
    private final WorkflowDefinitionRepository repository;

    public FindCurrentWorkflowQueryHandler(WorkflowCatalogue catalogue, WorkflowDefinitionRepository repository) {
        this.catalogue = catalogue;
        this.repository = repository;
    }

    @Override
    public DomainQueryResponse<WorkflowDefinition> handle(FindCurrentWorkflowQuery query) {
        return catalogue.current(query.kind()).flatMap(repository::find)
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
