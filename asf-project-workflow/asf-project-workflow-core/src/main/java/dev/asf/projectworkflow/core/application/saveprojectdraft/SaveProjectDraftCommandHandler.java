package dev.asf.projectworkflow.core.application.saveprojectdraft;

import dev.asf.projectworkflow.core.DraftRejection;
import dev.asf.projectworkflow.core.domain.model.ProjectDraft;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.port.ProjectDraftRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class SaveProjectDraftCommandHandler extends DomainCommandHandler<SaveProjectDraftCommand> {

    private final ProjectDraftRepository drafts;
    private final Clock clock;

    public SaveProjectDraftCommandHandler(ProjectDraftRepository drafts, Clock clock) {
        this.drafts = drafts;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(SaveProjectDraftCommand command) {
        ProjectKey key;
        try {
            key = new ProjectKey(command.key());
        } catch (IllegalArgumentException e) {
            return DomainCommandResponse.failResponse(DraftRejection.INVALID_KEY);
        }
        if (key.isDefault()) {
            return DomainCommandResponse.failResponse(DraftRejection.INVALID_KEY);
        }
        if (ProjectDraft.tooLarge(command.content())) {
            return DomainCommandResponse.failResponse(DraftRejection.TOO_LARGE);
        }
        return drafts.save(new ProjectDraft(key, command.content(), command.actor(), clock.instant()))
                ? DomainCommandResponse.successResponse(command.key())
                : DomainCommandResponse.failResponse(DraftRejection.PROJECT_EXISTS);
    }
}
