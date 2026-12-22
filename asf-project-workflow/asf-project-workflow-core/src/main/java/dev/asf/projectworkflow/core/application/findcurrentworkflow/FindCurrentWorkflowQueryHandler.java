package dev.asf.projectworkflow.core.application.findcurrentworkflow;

import dev.asf.projectworkflow.core.WorkflowCatalogue;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import java.util.Optional;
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
        var ref = switch (query.result()) {
            case CHANGE -> Optional.of(catalogue.current());
            case REVIEW -> catalogue.currentReview();
        };
        return ref.flatMap(repository::find)
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
