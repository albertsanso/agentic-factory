package dev.asf.changedelivery.core.application.takebackrelease;

import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.Releases;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class TakeBackReleaseCommandHandler extends DomainCommandHandler<TakeBackReleaseCommand> {

    private final ReleaseRepository releases;

    public TakeBackReleaseCommandHandler(ReleaseRepository releases) {
        this.releases = releases;
    }

    @Override
    public DomainCommandResponse handle(TakeBackReleaseCommand command) {
        var release = Releases.read(releases, command.project(), command.number(), command.revision());
        if (!release.takeBack(command.person())) {
            throw ReleaseRefusedException.conflict("This release does not wait for its sign-off");
        }
        Releases.store(releases, release);
        return DomainCommandResponse.successResponse(release.number());
    }
}
