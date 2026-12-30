package dev.asf.changedelivery.core.application.changerelease;

import dev.asf.changedelivery.core.ReleaseRefs;
import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.Releases;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import java.util.HashMap;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ChangeReleaseCommandHandler extends DomainCommandHandler<ChangeReleaseCommand> {

    private final ReleaseRepository releases;

    public ChangeReleaseCommandHandler(ReleaseRepository releases) {
        this.releases = releases;
    }

    @Override
    public DomainCommandResponse handle(ChangeReleaseCommand command) {
        var release = Releases.read(releases, command.project(), command.number(), command.revision());
        if (release.state() != ReleaseState.DRAFT) {
            throw ReleaseRefusedException.conflict("Only a draft can be changed: take it back first");
        }
        var changed = false;
        if (command.notes() != null) {
            try {
                changed = release.note(command.notes(), command.person());
            } catch (IllegalArgumentException e) {
                throw ReleaseRefusedException.invalid(e.getMessage());
            }
        }
        if (command.read() || !command.commits().isEmpty()) {
            var commits = new HashMap<String, String>();
            release.ranges().forEach(range -> commits.put(range.repository(), range.requested()));
            command.commits().forEach((repository, commit) -> {
                if (!commits.containsKey(repository)) {
                    throw ReleaseRefusedException.invalid(
                            "'%s' is no repository of the release".formatted(repository));
                }
                commits.put(repository, commit == null || commit.isBlank() ? null : ReleaseRefs.check(commit));
            });
            changed |= release.readAgain(commits, command.person());
        }
        if (changed) {
            Releases.store(releases, release);
        }
        return DomainCommandResponse.successResponse(release.number());
    }
}
