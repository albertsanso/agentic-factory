package dev.asf.workmanagement.core.application.submitintent;

import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class SubmitIntentCommandHandler extends DomainCommandHandler<SubmitIntentCommand> {

    private final WorkItemRepository repository;
    private final Clock clock;

    public SubmitIntentCommandHandler(WorkItemRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(SubmitIntentCommand command) {
        var intent = Intent.createNew(
                command.channel(), command.requester(), command.repository(), command.text(), clock.instant());
        var workItem = WorkItem.createNew(intent);
        repository.create(intent, workItem);
        return DomainCommandResponse.successResponse(workItem.id());
    }
}
