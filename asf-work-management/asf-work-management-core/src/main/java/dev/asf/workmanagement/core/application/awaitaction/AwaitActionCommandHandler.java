package dev.asf.workmanagement.core.application.awaitaction;

import dev.asf.platform.kernel.RunId;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.util.concurrent.atomic.AtomicReference;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class AwaitActionCommandHandler extends DomainCommandHandler<AwaitActionCommand> {

    private final WorkItemRepository repository;

    public AwaitActionCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(AwaitActionCommand command) {
        var awaited = new AtomicReference<RunId>();
        return repository.update(
                        command.workItemId(), workItem -> awaited.set(workItem.awaitAction(command.runId())))
                ? DomainCommandResponse.successResponse(awaited.get())
                : DomainCommandResponse.failResponse("Work item not found: " + command.workItemId());
    }
}
