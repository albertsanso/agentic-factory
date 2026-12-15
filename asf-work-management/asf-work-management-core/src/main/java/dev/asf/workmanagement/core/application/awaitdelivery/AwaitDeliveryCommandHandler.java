package dev.asf.workmanagement.core.application.awaitdelivery;

import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.util.concurrent.atomic.AtomicBoolean;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class AwaitDeliveryCommandHandler extends DomainCommandHandler<AwaitDeliveryCommand> {

    private final WorkItemRepository repository;

    public AwaitDeliveryCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(AwaitDeliveryCommand command) {
        var requested = new AtomicBoolean();
        return repository.update(
                        command.workItemId(), workItem -> requested.set(workItem.awaitDelivery(command.runId())))
                ? DomainCommandResponse.successResponse(requested.get())
                : DomainCommandResponse.failResponse("Work item not found: " + command.workItemId());
    }
}
