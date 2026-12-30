package dev.asf.changedelivery.core.application.takereleasedraft;

import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.Releases;
import dev.asf.changedelivery.core.domain.model.ReleaseDraft;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.port.ReleaseDraftRepository;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class TakeReleaseDraftCommandHandler extends DomainCommandHandler<TakeReleaseDraftCommand> {

    private final ReleaseRepository releases;
    private final ReleaseDraftRepository drafts;

    public TakeReleaseDraftCommandHandler(ReleaseRepository releases, ReleaseDraftRepository drafts) {
        this.releases = releases;
        this.drafts = drafts;
    }

    @Override
    public DomainCommandResponse handle(TakeReleaseDraftCommand command) {
        var release = Releases.read(releases, command.project(), command.number(), command.revision());
        if (release.state() != ReleaseState.DRAFT) {
            throw ReleaseRefusedException.conflict("Only a draft can be changed: take it back first");
        }
        var draft = drafts.find(command.draftId())
                .filter(found -> found.project().equals(command.project()) && found.number() == command.number())
                .orElseThrow(() -> new ReleaseRefusedException(
                        ReleaseRefusedException.Reason.NOT_FOUND, "There is no such draft"));
        if (draft.state() != ReleaseDraft.State.READY) {
            throw ReleaseRefusedException.conflict("This draft is not ready");
        }
        if (!release.workItems().containsAll(draft.mentioned())) {
            throw ReleaseRefusedException.conflict(
                    "The release no longer holds all that this draft names: ask for another one");
        }
        if (release.note(draft.text(), command.person())) {
            Releases.store(releases, release);
        }
        return DomainCommandResponse.successResponse(release.number());
    }
}
