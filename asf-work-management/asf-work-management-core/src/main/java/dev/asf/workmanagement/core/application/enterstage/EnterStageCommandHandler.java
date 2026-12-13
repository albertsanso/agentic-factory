package dev.asf.workmanagement.core.application.enterstage;

import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.util.concurrent.atomic.AtomicBoolean;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class EnterStageCommandHandler extends DomainCommandHandler<EnterStageCommand> {

    private final WorkItemRepository repository;

    public EnterStageCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(EnterStageCommand command) {
        var mayRequest = new AtomicBoolean();
        return repository.update(
                        command.workItemId(),
                        workItem -> mayRequest.set(
                                workItem.enterStage(command.stage(), command.runId(), command.after())))
                ? DomainCommandResponse.successResponse(mayRequest.get())
                : DomainCommandResponse.failResponse("Work item not found: " + command.workItemId());
    }
}
