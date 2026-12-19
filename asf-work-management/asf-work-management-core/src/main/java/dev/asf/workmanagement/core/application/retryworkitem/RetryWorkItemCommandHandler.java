package dev.asf.workmanagement.core.application.retryworkitem;

import dev.asf.workmanagement.core.WorkItemActions;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RetryWorkItemCommandHandler extends DomainCommandHandler<RetryWorkItemCommand> {

    private final WorkItemRepository repository;

    public RetryWorkItemCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(RetryWorkItemCommand command) {
        return WorkItemActions.apply(repository, command.workItemId(), workItem -> workItem.retry(command.actor()));
    }
}
