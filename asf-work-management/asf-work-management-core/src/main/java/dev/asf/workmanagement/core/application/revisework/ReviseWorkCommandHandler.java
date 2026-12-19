package dev.asf.workmanagement.core.application.revisework;

import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.util.concurrent.atomic.AtomicBoolean;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ReviseWorkCommandHandler extends DomainCommandHandler<ReviseWorkCommand> {

    private final WorkItemRepository repository;

    public ReviseWorkCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(ReviseWorkCommand command) {
        var result = new AtomicBoolean();
        return repository.update(command.workItemId(), workItem -> result.set(workItem.revise(command.stage(), command.runId(), command.after(), command.kind(), command.text(), command.countsAsRound())))
                ? DomainCommandResponse.successResponse(result.get())
                : DomainCommandResponse.failResponse("Work item not found: " + command.workItemId());
    }
}
