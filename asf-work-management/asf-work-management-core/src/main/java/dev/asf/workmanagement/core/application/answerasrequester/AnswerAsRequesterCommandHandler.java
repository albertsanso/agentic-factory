package dev.asf.workmanagement.core.application.answerasrequester;

import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.core.WorkItemActions;
import dev.asf.workmanagement.core.WorkItemRejection.NotFound;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class AnswerAsRequesterCommandHandler extends DomainCommandHandler<AnswerAsRequesterCommand> {

    private final WorkItemRepository repository;
    private final Projects projects;

    public AnswerAsRequesterCommandHandler(WorkItemRepository repository, Projects projects) {
        this.repository = repository;
        this.projects = projects;
    }

    @Override
    public DomainCommandResponse handle(AnswerAsRequesterCommand command) {
        var workItem = repository.find(command.workItemId());
        // The same answer as for a work item that does not exist.
        if (workItem.isEmpty() || !projects.maySubmit(command.user(), workItem.get().project())) {
            return DomainCommandResponse.failResponse(new NotFound());
        }
        return WorkItemActions.apply(
                repository,
                command.workItemId(),
                found -> found.answer(command.answer(), command.user(), command.question()));
    }
}
