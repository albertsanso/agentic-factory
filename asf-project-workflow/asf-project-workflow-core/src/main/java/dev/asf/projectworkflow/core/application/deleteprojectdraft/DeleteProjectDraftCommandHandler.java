package dev.asf.projectworkflow.core.application.deleteprojectdraft;

import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.port.ProjectDraftRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class DeleteProjectDraftCommandHandler extends DomainCommandHandler<DeleteProjectDraftCommand> {

    private final ProjectDraftRepository drafts;

    public DeleteProjectDraftCommandHandler(ProjectDraftRepository drafts) {
        this.drafts = drafts;
    }

    @Override
    public DomainCommandResponse handle(DeleteProjectDraftCommand command) {
        try {
            drafts.delete(new ProjectKey(command.key()));
        } catch (IllegalArgumentException e) {
            // Nothing can have this key, so there is nothing to remove.
            return DomainCommandResponse.successResponse(command.key());
        }
        return DomainCommandResponse.successResponse(command.key());
    }
}
