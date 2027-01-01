package dev.asf.changedelivery.core.application.readrelease;

import dev.asf.changedelivery.core.CommittedWork;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.ReleaseBuilds;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * A failure that repeating cannot fix is shown with its repository; any other exception leaves the event to be retried.
 */
public class ReadReleaseCommandHandler extends DomainCommandHandler<ReadReleaseCommand> {

    private final ReleaseRepository releases;
    private final ChangeSetRepository changeSets;
    private final DeliveryTargets targets;
    private final SourceHost host;

    private final ReleaseBuilds builds;

    public ReadReleaseCommandHandler(
            ReleaseRepository releases,
            ChangeSetRepository changeSets,
            DeliveryTargets targets,
            SourceHost host,
            ReleaseBuilds builds) {
        this.builds = builds;
        this.releases = releases;
        this.changeSets = changeSets;
        this.targets = targets;
        this.host = host;
    }

    @Override
    public DomainCommandResponse handle(ReadReleaseCommand command) {
        var release = releases.find(command.project(), command.number())
                .filter(found -> found.state() == ReleaseState.DRAFT && found.reading())
                .orElse(null);
        if (release != null) {
            var found = release.ranges().stream().map(this::read).toList();
            // A draft that somebody changed meanwhile is read again for that change.
            if (release.read(found) && !releases.update(release)) {
                throw new IllegalStateException("Release %d of %s changed while it was read"
                        .formatted(release.number(), release.project()));
            }
        }
        return DomainCommandResponse.successResponse(command.number());
    }

    private ReleaseRange read(ReleaseRange range) {
        var target = targets.find(range.repository()).orElse(null);
        if (target == null) {
            return range.failed("The repository no longer delivers pull requests");
        }
        try {
            var credential = host.credential(target.github());
            var base = target.base() != null ? target.base() : host.defaultBranch(credential, target.github());
            var newest = host.branchHead(credential, target.github(), base);
            var head = range.requested() == null
                    ? newest
                    : host.commit(credential, target.github(), range.requested());
            var from = host.commit(credential, target.github(), range.from());
            if (!head.equals(newest)
                    && !host.compare(credential, target.github(), head, newest).descends()) {
                return range.failed("The commit %s is not on the branch %s".formatted(head, base));
            }
            var comparison = host.compare(credential, target.github(), from, head);
            if (!comparison.descends()) {
                return range.failed(
                        "The commit %s does not descend from %s, where the release starts".formatted(head, from));
            }
            var read = range.read(from, head, new CommittedWork(changeSets, host)
                    .of(range.repository(), target.github(), credential, base, head, comparison));
            return read.nothingNew() ? read : read.built(builds.of(credential, target, head));
        } catch (DeliveryRefused e) {
            return range.failed(e.getMessage());
        }
    }
}
