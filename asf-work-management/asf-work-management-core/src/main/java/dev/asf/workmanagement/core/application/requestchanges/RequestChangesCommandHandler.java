package dev.asf.workmanagement.core.application.requestchanges;

import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.util.concurrent.atomic.AtomicBoolean;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RequestChangesCommandHandler extends DomainCommandHandler<RequestChangesCommand> {

    private final WorkItemRepository repository;

    public RequestChangesCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(RequestChangesCommand command) {
        var mayRequest = new AtomicBoolean();
        return repository.update(
                        command.workItemId(),
                        workItem -> mayRequest.set(
                                workItem.requestChanges(
                                command.stage(), command.runId(), command.after(), command.comment())))
                ? DomainCommandResponse.successResponse(mayRequest.get())
                : DomainCommandResponse.failResponse("Work item not found: " + command.workItemId());
    }
}
