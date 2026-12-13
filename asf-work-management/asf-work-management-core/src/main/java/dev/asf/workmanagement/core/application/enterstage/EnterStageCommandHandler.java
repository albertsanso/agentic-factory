package dev.asf.workmanagement.core.application.enterstage;

import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class EnterStageCommandHandler extends DomainCommandHandler<EnterStageCommand> {

    private final WorkItemRepository repository;

    public EnterStageCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(EnterStageCommand command) {
        return repository.update(command.workItemId(), workItem -> workItem.enterStage(command.stage()))
                ? DomainCommandResponse.successResponse(command.workItemId())
                : DomainCommandResponse.failResponse("Work item not found: " + command.workItemId());
    }
}
