package dev.asf.changedelivery.core.application.submitrelease;

import dev.asf.changedelivery.core.AuditPackComposer;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.ReleaseBuilds;
import dev.asf.changedelivery.core.ReleaseDigest;
import dev.asf.changedelivery.core.ReleaseEvidence;
import dev.asf.changedelivery.core.ReleaseReadiness;
import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.ReleaseTags;
import dev.asf.changedelivery.core.Releases;
import dev.asf.changedelivery.core.domain.model.OpenPoint;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.model.ReleaseSubmission;
import dev.asf.changedelivery.core.domain.port.AuditPackRepository;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.Workflows;
import java.time.Clock;
import java.util.List;
import java.util.stream.Collectors;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Looks at the builds again, then opens the sign-off if nothing holds it, under the rules of the workflow version that
 * the project has now.
 */
public class SubmitReleaseCommandHandler extends DomainCommandHandler<SubmitReleaseCommand> {

    private final ReleaseRepository releases;
    private final DeliveryTargets targets;
    private final SourceHost host;
    private final ReleaseBuilds builds;
    private final ReleaseEvidence evidence;
    private final Projects projects;
    private final Workflows workflows;
    private final Clock clock;
    private final AuditPackComposer composer;
    private final AuditPackRepository packs;

    public SubmitReleaseCommandHandler(
            ReleaseRepository releases,
            DeliveryTargets targets,
            SourceHost host,
            ReleaseBuilds builds,
            ReleaseEvidence evidence,
            Projects projects,
            Workflows workflows,
            AuditPackComposer composer,
            AuditPackRepository packs,
            Clock clock) {
        this.composer = composer;
        this.packs = packs;
        this.releases = releases;
        this.targets = targets;
        this.host = host;
        this.builds = builds;
        this.evidence = evidence;
        this.projects = projects;
        this.workflows = workflows;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(SubmitReleaseCommand command) {
        var release = Releases.read(releases, command.project(), command.number(), command.revision());
        if (release.state() != ReleaseState.DRAFT) {
            throw ReleaseRefusedException.conflict("Only a draft can be submitted");
        }
        var workflow = projects.find(command.project())
                .flatMap(project -> workflows.find(project.workflow()))
                .orElse(null);
        if (workflow == null || workflow.release() == null) {
            throw ReleaseRefusedException.conflict(
                    "The workflow of the project says nothing about releases any more");
        }
        var rules = workflow.release();
        var judged = release.built(release.ranges().stream().map(this::built).toList());

        var items = evidence.of(release);
        var open = ReleaseReadiness.open(
                release.reading(), release.ranges(), items, release.statements(), rules.auditPack());
        if (!open.isEmpty()) {
            // What was seen of the builds is kept, so that the release shows why it is held.
            if (judged) {
                Releases.store(releases, release);
            }
            throw ReleaseRefusedException.conflict("The sign-off cannot open: "
                    + open.stream().map(OpenPoint::description).collect(Collectors.joining("; ")));
        }
        release.ranges().forEach(range -> tagIsFree(release.version(), range));
        var pack = rules.auditPack() ? composer.compose(release, items, workflow.ref()) : null;
        var manifest = pack == null ? null : pack.manifestSha256();
        release.submit(new ReleaseSubmission(
                ReleaseDigest.of(release, items, manifest),
                workflow.ref(),
                rules.approvers(),
                rules.signature(),
                rules.auditPack(),
                command.person(),
                clock.instant(),
                List.of(),
                pack == null ? null : pack.id(),
                manifest));
        Releases.store(releases, release, () -> {
            if (pack != null) {
                packs.add(pack.id(), release.project(), release.number(), pack.files());
            }
        });
        return DomainCommandResponse.successResponse(release.number());
    }

    /** A signed version cannot change, so a tag of another commit has to be seen before people sign. */
    private void tagIsFree(String version, ReleaseRange range) {
        if (range.head() == null || range.nothingNew()) {
            return;
        }
        var tags = new ReleaseTags(targets, host);
        try {
            var tagged = tags.taggedCommit(range, version).filter(commit -> !commit.equals(range.head()));
            if (tagged.isPresent()) {
                throw ReleaseRefusedException.conflict("The sign-off cannot open: "
                        + ReleaseTags.exists(tags.name(range.repository(), version), tagged.get()));
            }
        } catch (DeliveryRefused e) {
            throw ReleaseRefusedException.conflict(e.getMessage());
        }
    }

    private ReleaseRange built(ReleaseRange range) {
        if (range.head() == null || range.nothingNew()) {
            return range;
        }
        var target = targets.find(range.repository()).orElse(null);
        if (target == null) {
            throw ReleaseRefusedException.conflict(
                    "'%s' no longer delivers pull requests".formatted(range.repository()));
        }
        try {
            return range.built(builds.of(host.credential(target.github()), target, range.head()));
        } catch (DeliveryRefused e) {
            throw ReleaseRefusedException.conflict(e.getMessage());
        }
    }
}
