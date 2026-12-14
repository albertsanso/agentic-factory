package dev.asf.workmanagement.core.application.rework;

import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.util.concurrent.atomic.AtomicBoolean;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ReworkCommandHandler extends DomainCommandHandler<ReworkCommand> {

    private final WorkItemRepository repository;

    public ReworkCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(ReworkCommand command) {
        var mayRequest = new AtomicBoolean();
        return repository.update(
                        command.workItemId(),
                        workItem -> mayRequest.set(
                                workItem.rework(command.stage(), command.runId(), command.after())))
                ? DomainCommandResponse.successResponse(mayRequest.get())
                : DomainCommandResponse.failResponse("Work item not found: " + command.workItemId());
    }
}
