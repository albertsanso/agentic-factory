package dev.asf.workmanagement.core.application.resumeworkitem;

import dev.asf.workmanagement.core.WorkItemActions;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ResumeWorkItemCommandHandler extends DomainCommandHandler<ResumeWorkItemCommand> {

    private final WorkItemRepository repository;

    public ResumeWorkItemCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(ResumeWorkItemCommand command) {
        return WorkItemActions.apply(repository, command.workItemId(), workItem -> workItem.resume(command.actor()));
    }
}
