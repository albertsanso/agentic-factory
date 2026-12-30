package dev.asf.changedelivery.core.domain.model;

import dev.asf.changedelivery.core.domain.port.SourceHost.ComparedCommit;
import dev.asf.changedelivery.core.domain.port.SourceHost.Comparison;
import dev.asf.changedelivery.core.domain.port.SourceHost.LinkedPullRequest;
import dev.asf.platform.kernel.WorkItemId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * What the commits of one repository between two releases are: the work of the factory, and everything else. It follows
 * the first parents from the newest commit, and gives each of them what only its other parents bring. So every commit of
 * the range belongs to some entry, and nothing rests on a list that somebody keeps.
 *
 * <p>{@code unrecorded} are the work items whose merge the factory has not recorded yet: they hold a release until it is
 * read again.
 */
public record ReleaseContents(List<Work> work, List<Outside> outside, List<WorkItemId> unrecorded) {

    public ReleaseContents {
        work = List.copyOf(work);
        outside = List.copyOf(outside);
        unrecorded = List.copyOf(unrecorded);
    }

    /** A work item with its pull request, and the commits of the range that brought it. */
    public record Work(WorkItemId workItemId, int pullRequest, String url, List<String> commits) {}

    /**
     * A change that the factory did not make: named by its pull request, or, where {@code pullRequest} is null, by its
     * commit.
     */
    public record Outside(
            Integer pullRequest, String url, String title, String commit, String author, List<String> commits) {}

    /** The pull request of a work item. {@code merged} says that the factory has recorded its merge. */
    public record Delivered(WorkItemId workItemId, int number, String url, boolean merged) {}

    /**
     * What the factory knows of the repository: its work items by the commits that it pushed or recorded as their merge,
     * and by the numbers of their pull requests.
     */
    public record Known(Map<String, Delivered> byCommit, Map<Integer, Delivered> byNumber) {}

    /** The commits from {@code head} along the first parents, as far as the comparison has them, newest first. */
    public static List<ComparedCommit> firstParents(String head, Comparison comparison) {
        var commits = bySha(comparison);
        var chain = new ArrayList<ComparedCommit>();
        for (var commit = commits.get(head); commit != null; ) {
            chain.add(commit);
            commit = commit.parents().isEmpty() ? null : commits.get(commit.parents().getFirst());
        }
        return chain;
    }

    private static Map<String, ComparedCommit> bySha(Comparison comparison) {
        return comparison.commits().stream()
                .collect(Collectors.toMap(
                        ComparedCommit::sha, Function.identity(), (one, _) -> one, LinkedHashMap::new));
    }

    /**
     * {@code pullRequests} are those of the commits of {@link #firstParents} that {@code known} has no work item for.
     * {@code baseBranch} is the branch that releases come from.
     */
    public static ReleaseContents of(
            String head,
            String baseBranch,
            Comparison comparison,
            Known known,
            Map<String, List<LinkedPullRequest>> pullRequests) {
        var commits = bySha(comparison);
        var chain = firstParents(head, comparison).reversed();
        var onChain = chain.stream().map(ComparedCommit::sha).collect(Collectors.toSet());
        var found = new Found();
        var seen = new HashSet<String>();
        for (var commit : chain) {
            var behind = behind(commit, commits, onChain, seen);
            var brought = new ArrayList<String>();
            brought.add(commit.sha());
            brought.addAll(behind);

            var delivered = known.byCommit().get(commit.sha());
            var linked = pullRequests.getOrDefault(commit.sha(), List.of());
            if (delivered == null) {
                delivered = linked.stream()
                        .map(request -> known.byNumber().get(request.number()))
                        .filter(java.util.Objects::nonNull)
                        .findFirst()
                        .orElse(null);
            }
            if (delivered != null) {
                found.work(delivered, brought);
            } else {
                found.outside(
                        commit,
                        linked.stream()
                                .filter(request -> request.merged() && baseBranch.equals(request.baseBranch()))
                                .findFirst()
                                .orElse(null),
                        brought);
            }
            // A merge of the factory can lie behind another merge, as when the base branch was merged the wrong way round.
            for (var sha : behind) {
                var hidden = known.byCommit().get(sha);
                if (hidden != null) {
                    found.work(hidden, List.of(sha));
                }
            }
        }
        return found.contents();
    }

    /** What only the other parents of {@code commit} bring, and no earlier commit of the chain brought. */
    private static List<String> behind(
            ComparedCommit commit, Map<String, ComparedCommit> commits, Set<String> onChain, Set<String> seen) {
        var behind = new ArrayList<String>();
        var open = new ArrayDeque<>(commit.parents().stream().skip(1).toList());
        while (!open.isEmpty()) {
            var next = commits.get(open.pop());
            if (next != null && !onChain.contains(next.sha()) && seen.add(next.sha())) {
                behind.add(next.sha());
                open.addAll(next.parents());
            }
        }
        return behind;
    }

    /** Puts together what several commits say of the same work item or pull request. */
    private static final class Found {

        private final Map<WorkItemId, Delivered> delivered = new LinkedHashMap<>();
        private final Map<WorkItemId, Set<String>> ofWork = new LinkedHashMap<>();
        private final Map<String, Outside> outside = new LinkedHashMap<>();
        private final Map<String, Set<String>> ofOutside = new LinkedHashMap<>();

        void work(Delivered one, List<String> commits) {
            delivered.putIfAbsent(one.workItemId(), one);
            ofWork.computeIfAbsent(one.workItemId(), _ -> new LinkedHashSet<>()).addAll(commits);
        }

        void outside(ComparedCommit commit, LinkedPullRequest request, List<String> commits) {
            var key = request == null ? commit.sha() : "#" + request.number();
            outside.putIfAbsent(key, request == null
                    ? new Outside(null, null, commit.subject(), commit.sha(), commit.author(), List.of())
                    : new Outside(
                            request.number(), request.url(), request.title(), commit.sha(), commit.author(), List.of()));
            ofOutside.computeIfAbsent(key, _ -> new LinkedHashSet<>()).addAll(commits);
        }

        ReleaseContents contents() {
            var work = delivered.values().stream()
                    .map(one -> new Work(
                            one.workItemId(), one.number(), one.url(), List.copyOf(ofWork.get(one.workItemId()))))
                    .toList();
            var others = outside.entrySet().stream()
                    .map(entry -> {
                        var one = entry.getValue();
                        return new Outside(one.pullRequest(), one.url(), one.title(), one.commit(), one.author(),
                                List.copyOf(ofOutside.get(entry.getKey())));
                    })
                    .toList();
            var unrecorded = delivered.values().stream()
                    .filter(one -> !one.merged())
                    .map(Delivered::workItemId)
                    .toList();
            return new ReleaseContents(work, others, unrecorded);
        }
    }
}
