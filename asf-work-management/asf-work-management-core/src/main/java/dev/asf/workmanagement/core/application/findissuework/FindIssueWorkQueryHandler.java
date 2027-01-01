package dev.asf.workmanagement.core.application.findissuework;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.IssueWorkIds;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindIssueWorkQueryHandler extends DomainQueryHandler<FindIssueWorkQuery, WorkItemId> {

    private final WorkItemRepository repository;

    public FindIssueWorkQueryHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainQueryResponse<WorkItemId> handle(FindIssueWorkQuery query) {
        var id = IssueWorkIds.workItem(query.label());
        return repository.find(id).isPresent()
                ? DomainQueryResponse.sucessResponse(id)
                : DomainQueryResponse.failResponse(null);
    }
}
