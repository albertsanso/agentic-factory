package dev.asf.changedelivery.core.application.cancelrelease;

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

public class CancelReleaseCommandHandler extends DomainCommandHandler<CancelReleaseCommand> {

    private final ReleaseRepository releases;
    private final AuditPackRepository packs;
    private final Clock clock;

    public CancelReleaseCommandHandler(ReleaseRepository releases, AuditPackRepository packs, Clock clock) {
        this.releases = releases;
        this.packs = packs;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(CancelReleaseCommand command) {
        var release = Releases.read(releases, command.project(), command.number(), command.revision());
        var waited = release.state() == ReleaseState.IN_SIGN_OFF;
        // No tag is made yet, so none can stand in the way of cancelling.
        if (!release.cancel(false, command.person())) {
            throw ReleaseRefusedException.conflict("This release can no longer be cancelled");
        }
        Releases.store(releases, release, waited
                ? AuditPacks.adding(
                        packs, release, AuditPackComposer.notSigned("CANCELLED", command.person(), clock.instant()))
                : () -> {});
        return DomainCommandResponse.successResponse(release.number());
    }
}
