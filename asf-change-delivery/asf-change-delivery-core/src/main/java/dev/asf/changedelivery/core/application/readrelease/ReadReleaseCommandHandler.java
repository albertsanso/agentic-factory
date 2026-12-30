package dev.asf.changedelivery.core.application.readrelease;

import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.ReleaseBuilds;
import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.model.ChangeSetStatus;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseContents;
import dev.asf.changedelivery.core.domain.model.ReleaseContents.Delivered;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.changedelivery.core.domain.port.SourceHost.ComparedCommit;
import dev.asf.changedelivery.core.domain.port.SourceHost.LinkedPullRequest;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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
            var read = range.read(from, head, contents(range, target.github(), credential, base, head, comparison));
            return read.nothingNew() ? read : read.built(builds.of(credential, target, head));
        } catch (DeliveryRefused e) {
            return range.failed(e.getMessage());
        }
    }

    private ReleaseContents contents(
            ReleaseRange range,
            String github,
            Credential credential,
            String base,
            String head,
            SourceHost.Comparison comparison) {
        var shas = new HashSet<String>();
        comparison.commits().forEach(commit -> shas.add(commit.sha()));
        var byCommit = new HashMap<String, Delivered>();
        changeSets.findOf(range.repository(), shas, List.of()).forEach(set -> byCommit(set, shas, byCommit));

        var pullRequests = new HashMap<String, List<LinkedPullRequest>>();
        for (ComparedCommit commit : ReleaseContents.firstParents(head, comparison)) {
            if (!byCommit.containsKey(commit.sha())) {
                pullRequests.put(commit.sha(), host.pullRequestsOf(credential, github, commit.sha()));
            }
        }
        var numbers = pullRequests.values().stream()
                .flatMap(List::stream)
                .map(LinkedPullRequest::number)
                .distinct()
                .toList();
        Map<Integer, Delivered> byNumber = new HashMap<>();
        changeSets.findOf(range.repository(), List.of(), numbers).stream()
                .filter(ReadReleaseCommandHandler::delivers)
                .forEach(set -> byNumber.put(set.number(), delivered(set)));
        return ReleaseContents.of(
                head, base, comparison, new ReleaseContents.Known(byCommit, byNumber), pullRequests);
    }

    private static void byCommit(ChangeSet set, HashSet<String> shas, Map<String, Delivered> byCommit) {
        if (!delivers(set)) {
            return;
        }
        var delivered = delivered(set);
        var merge = set.follow().mergeCommit();
        if (merge != null && shas.contains(merge)) {
            byCommit.put(merge, delivered);
        }
        set.follow().factoryCommits().stream()
                .filter(shas::contains)
                .forEach(commit -> byCommit.putIfAbsent(commit, delivered));
    }

    /** A pull request that was closed or given up delivered nothing: its commits came some other way. */
    private static boolean delivers(ChangeSet set) {
        return set.number() != null
                && set.status() != ChangeSetStatus.CLOSED
                && set.status() != ChangeSetStatus.WITHDRAWN;
    }

    private static Delivered delivered(ChangeSet set) {
        return new Delivered(set.workItemId(), set.number(), set.url(), set.status() == ChangeSetStatus.MERGED);
    }
}
