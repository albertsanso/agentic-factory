package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.model.ChangeSetStatus;
import dev.asf.changedelivery.core.domain.model.ReleaseContents;
import dev.asf.changedelivery.core.domain.model.ReleaseContents.Delivered;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.changedelivery.core.domain.port.SourceHost.ComparedCommit;
import dev.asf.changedelivery.core.domain.port.SourceHost.LinkedPullRequest;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Which work items the commits between two points of a repository belong to. */
public class CommittedWork {

    private final ChangeSetRepository changeSets;
    private final SourceHost host;

    public CommittedWork(ChangeSetRepository changeSets, SourceHost host) {
        this.changeSets = changeSets;
        this.host = host;
    }

    /** {@code repository} is the configured name, and {@code base} the branch that its commits come from. */
    public ReleaseContents of(
            String repository,
            String github,
            Credential credential,
            String base,
            String head,
            SourceHost.Comparison comparison) {
        var shas = new HashSet<String>();
        comparison.commits().forEach(commit -> shas.add(commit.sha()));
        var byCommit = new HashMap<String, Delivered>();
        changeSets.findOf(repository, shas, List.of()).forEach(set -> byCommit(set, shas, byCommit));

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
        changeSets.findOf(repository, List.of(), numbers).stream()
                .filter(CommittedWork::delivers)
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
