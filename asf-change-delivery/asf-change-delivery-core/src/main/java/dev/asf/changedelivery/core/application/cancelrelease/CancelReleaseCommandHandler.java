package dev.asf.changedelivery.core.application.cancelrelease;

import dev.asf.changedelivery.core.AuditPackComposer;
import dev.asf.changedelivery.core.AuditPacks;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.ReleaseTags;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.Releases;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.port.AuditPackRepository;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import java.time.Clock;
import java.util.Optional;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class CancelReleaseCommandHandler extends DomainCommandHandler<CancelReleaseCommand> {

    private final ReleaseRepository releases;
    private final AuditPackRepository packs;
    private final Clock clock;
    private final ReleaseTags tags;

    public CancelReleaseCommandHandler(
            ReleaseRepository releases, AuditPackRepository packs, ReleaseTags tags, Clock clock) {
        this.tags = tags;
        this.releases = releases;
        this.packs = packs;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(CancelReleaseCommand command) {
        var release = Releases.read(releases, command.project(), command.number(), command.revision());
        var waited = release.state() == ReleaseState.IN_SIGN_OFF;
        if (!release.cancel(hasTag(release), command.person())) {
            throw ReleaseRefusedException.conflict("This release can no longer be cancelled");
        }
        Releases.store(releases, release, waited
                ? AuditPacks.adding(
                        packs, release, AuditPackComposer.notSigned("CANCELLED", command.person(), clock.instant()))
                : () -> {});
        return DomainCommandResponse.successResponse(release.number());
    }

    /** Also a tag that was made and not recorded yet, as after a stop, keeps a signed release. */
    private boolean hasTag(Release release) {
        if (release.tagged()) {
            return true;
        }
        try {
            return release.untagged().stream()
                    .anyMatch(range -> tags.taggedCommit(range, release.version())
                            .equals(Optional.of(range.head())));
        } catch (DeliveryRefused e) {
            throw ReleaseRefusedException.conflict(
                    "Whether a tag exists cannot be seen, so the release stays: " + e.getMessage());
        }
    }
}
