package dev.asf.workmanagement.core.application.completeworkitem;

import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class CompleteWorkItemCommandHandler extends DomainCommandHandler<CompleteWorkItemCommand> {

    private final WorkItemRepository repository;

    public CompleteWorkItemCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(CompleteWorkItemCommand command) {
        return repository.update(command.workItemId(), workItem -> workItem.complete(command.runId()))
                ? DomainCommandResponse.successResponse(command.workItemId())
                : DomainCommandResponse.failResponse("Work item not found: " + command.workItemId());
    }
}
