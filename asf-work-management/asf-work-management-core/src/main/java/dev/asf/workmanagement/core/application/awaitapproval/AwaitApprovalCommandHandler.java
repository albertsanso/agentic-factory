package dev.asf.workmanagement.core.application.awaitapproval;

import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.util.concurrent.atomic.AtomicBoolean;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class AwaitApprovalCommandHandler extends DomainCommandHandler<AwaitApprovalCommand> {

    private final WorkItemRepository repository;

    public AwaitApprovalCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(AwaitApprovalCommand command) {
        var mayOpen = new AtomicBoolean();
        return repository.update(
                        command.workItemId(), workItem -> mayOpen.set(workItem.awaitApproval(command.runId())))
                ? DomainCommandResponse.successResponse(mayOpen.get())
                : DomainCommandResponse.failResponse("Work item not found: " + command.workItemId());
    }
}
