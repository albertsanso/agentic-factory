package dev.asf.workmanagement.core.application.answerworkitem;

import dev.asf.workmanagement.core.WorkItemActions;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class AnswerWorkItemCommandHandler extends DomainCommandHandler<AnswerWorkItemCommand> {

    private final WorkItemRepository repository;

    public AnswerWorkItemCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(AnswerWorkItemCommand command) {
        return WorkItemActions.apply(repository, command.workItemId(), workItem -> workItem.answer(command.answer(), command.actor(), command.question()));
    }
}
