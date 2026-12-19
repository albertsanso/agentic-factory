package dev.asf.workmanagement.core.application.cancelworkitem;

import dev.asf.workmanagement.core.WorkItemActions;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class CancelWorkItemCommandHandler extends DomainCommandHandler<CancelWorkItemCommand> {

    private final WorkItemRepository repository;

    public CancelWorkItemCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(CancelWorkItemCommand command) {
        return WorkItemActions.apply(repository, command.workItemId(), workItem -> workItem.cancel(command.actor()));
    }
}
