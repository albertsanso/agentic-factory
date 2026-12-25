package dev.asf.workmanagement.core.application.blockworkitem;

import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class BlockWorkItemCommandHandler extends DomainCommandHandler<BlockWorkItemCommand> {

    private final WorkItemRepository repository;

    public BlockWorkItemCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(BlockWorkItemCommand command) {
        return repository.update(command.workItemId(), workItem -> workItem.block(command.runId(), command.reason(), command.roundsUsedBy()))
                ? DomainCommandResponse.successResponse(command.workItemId())
                : DomainCommandResponse.failResponse("Work item not found: " + command.workItemId());
    }
}
