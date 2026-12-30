package dev.asf.changedelivery.core.application.cancelrelease;

import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.Releases;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class CancelReleaseCommandHandler extends DomainCommandHandler<CancelReleaseCommand> {

    private final ReleaseRepository releases;

    public CancelReleaseCommandHandler(ReleaseRepository releases) {
        this.releases = releases;
    }

    @Override
    public DomainCommandResponse handle(CancelReleaseCommand command) {
        var release = Releases.read(releases, command.project(), command.number(), command.revision());
        // No tag is made yet, so none can stand in the way.
        if (!release.cancel(false, command.person())) {
            throw ReleaseRefusedException.conflict("This release can no longer be cancelled");
        }
        Releases.store(releases, release);
        return DomainCommandResponse.successResponse(release.number());
    }
}
