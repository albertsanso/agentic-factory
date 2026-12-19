package dev.asf.workmanagement.core.application.mergeworkitem;

import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class MergeWorkItemCommandHandler extends DomainCommandHandler<MergeWorkItemCommand> {

    private final WorkItemRepository repository;

    public MergeWorkItemCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(MergeWorkItemCommand command) {
        return repository.update(command.workItemId(), workItem -> workItem.merged())
                ? DomainCommandResponse.successResponse(command.workItemId())
                : DomainCommandResponse.failResponse("Work item not found: " + command.workItemId());
    }
}
