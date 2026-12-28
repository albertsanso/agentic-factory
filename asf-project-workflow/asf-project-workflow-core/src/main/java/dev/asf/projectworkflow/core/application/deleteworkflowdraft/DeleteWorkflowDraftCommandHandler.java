package dev.asf.projectworkflow.core.application.deleteworkflowdraft;

import dev.asf.projectworkflow.core.domain.port.WorkflowDraftRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class DeleteWorkflowDraftCommandHandler extends DomainCommandHandler<DeleteWorkflowDraftCommand> {

    private final WorkflowDraftRepository drafts;

    public DeleteWorkflowDraftCommandHandler(WorkflowDraftRepository drafts) {
        this.drafts = drafts;
    }

    @Override
    public DomainCommandResponse handle(DeleteWorkflowDraftCommand command) {
        drafts.delete(command.name());
        return DomainCommandResponse.successResponse(command.name());
    }
}
