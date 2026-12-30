package dev.asf.changedelivery.core.application.takebackrelease;

import dev.asf.changedelivery.core.AuditPackComposer;
import dev.asf.changedelivery.core.AuditPacks;
import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.Releases;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.port.AuditPackRepository;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class TakeBackReleaseCommandHandler extends DomainCommandHandler<TakeBackReleaseCommand> {

    private final ReleaseRepository releases;
    private final AuditPackRepository packs;
    private final Clock clock;

    public TakeBackReleaseCommandHandler(ReleaseRepository releases, AuditPackRepository packs, Clock clock) {
        this.releases = releases;
        this.packs = packs;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(TakeBackReleaseCommand command) {
        var release = Releases.read(releases, command.project(), command.number(), command.revision());
        var waited = release.state() == ReleaseState.IN_SIGN_OFF;
        // No tag is made yet, so none can stand in the way of cancelling.
        if (!release.takeBack(command.person())) {
            throw ReleaseRefusedException.conflict("This release does not wait for its sign-off");
        }
        Releases.store(releases, release, waited
                ? AuditPacks.adding(
                        packs, release, AuditPackComposer.notSigned("TAKEN_BACK", command.person(), clock.instant()))
                : () -> {});
        return DomainCommandResponse.successResponse(release.number());
    }
}
