package dev.asf.workmanagement.core.application.awaitreview;

import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.util.concurrent.atomic.AtomicBoolean;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class AwaitReviewCommandHandler extends DomainCommandHandler<AwaitReviewCommand> {

    private final WorkItemRepository repository;

    public AwaitReviewCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(AwaitReviewCommand command) {
        var result = new AtomicBoolean();
        return repository.update(command.workItemId(), workItem -> result.set(workItem.inReview(command.runId())))
                ? DomainCommandResponse.successResponse(result.get())
                : DomainCommandResponse.failResponse("Work item not found: " + command.workItemId());
    }
}
