package dev.asf.workmanagement.core.application.findworkitem;

import dev.asf.workmanagement.core.WorkItemDetails;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindWorkItemQueryHandler extends DomainQueryHandler<FindWorkItemQuery, WorkItemDetails> {

    private final WorkItemRepository repository;

    public FindWorkItemQueryHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainQueryResponse<WorkItemDetails> handle(FindWorkItemQuery query) {
        return repository
                .find(query.workItemId())
                .map(WorkItemDetails::from)
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
