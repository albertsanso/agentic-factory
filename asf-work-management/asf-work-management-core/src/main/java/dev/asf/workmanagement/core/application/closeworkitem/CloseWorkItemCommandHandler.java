package dev.asf.workmanagement.core.application.closeworkitem;

import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class CloseWorkItemCommandHandler extends DomainCommandHandler<CloseWorkItemCommand> {

    private final WorkItemRepository repository;

    public CloseWorkItemCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(CloseWorkItemCommand command) {
        return repository.update(command.workItemId(), workItem -> workItem.closed(command.reason()))
                ? DomainCommandResponse.successResponse(command.workItemId())
                : DomainCommandResponse.failResponse("Work item not found: " + command.workItemId());
    }
}
