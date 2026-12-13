package dev.asf.workmanagement.core;

import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class CompleteWorkItemCommandHandler extends DomainCommandHandler<CompleteWorkItemCommand> {

    private final WorkItemRepository repository;

    public CompleteWorkItemCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(CompleteWorkItemCommand command) {
        return repository.update(command.workItemId(), WorkItem::complete)
                ? DomainCommandResponse.successResponse(command.workItemId())
                : DomainCommandResponse.failResponse("Work item not found: " + command.workItemId());
    }
}
