package dev.asf.workmanagement.core.application.pauseworkitem;

import dev.asf.workmanagement.core.WorkItemActions;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class PauseWorkItemCommandHandler extends DomainCommandHandler<PauseWorkItemCommand> {

    private final WorkItemRepository repository;

    public PauseWorkItemCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(PauseWorkItemCommand command) {
        return WorkItemActions.apply(repository, command.workItemId(), workItem -> workItem.pause(command.actor()));
    }
}
