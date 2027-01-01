package dev.asf.workmanagement.core;

import dev.asf.governance.api.MergeReview;
import dev.asf.governance.api.MergeSamples;
import dev.asf.agentexecution.api.RunCosts;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.PullRequestOutcome;
import dev.asf.governance.api.GateRecords;
import dev.asf.governance.api.WorkHistory;
import dev.asf.governance.api.WorkHistory.EndedWork;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.core.EndedChange.Ending;
import dev.asf.workmanagement.core.EndedChange.PullRequest;
import dev.asf.workmanagement.core.IterationReport.Cost;
import dev.asf.workmanagement.core.domain.port.WorkFigures;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Collects what is known about the work that ended. Each context is asked once, however many work items there are. */
public class EndedChanges {

    private final Projects projects;
    private final WorkHistory history;
    private final WorkFigures workItems;
    private final GateRecords gates;
    private final ChangeDeliveryApi delivery;
    private final RunCosts costs;
    private final MergeSamples samples;

    public EndedChanges(
            Projects projects,
            WorkHistory history,
            WorkFigures workItems,
            GateRecords gates,
            ChangeDeliveryApi delivery,
            RunCosts costs,
            MergeSamples samples) {
        this.projects = projects;
        this.history = history;
        this.workItems = workItems;
        this.gates = gates;
        this.delivery = delivery;
        this.costs = costs;
        this.samples = samples;
    }

    /** Those from {@code from} and before {@code until}, of the projects among {@code asked} that the user may see. */
    public List<EndedChange> of(String user, Set<String> asked, Instant from, Instant until) {
        var visible = VisibleProjects.of(projects.accessOf(user), asked);
        // A work item ends once.
        var ended = history.ended(from, until).stream()
                .collect(Collectors.toMap(EndedWork::workItemId, Function.identity(), (first, _) -> first));
        return collect(ended, workItems.changes(ended.keySet(), visible));
    }

    /** What ended in a span, and what reached production, which may have ended long before. */
    public record Ends(List<EndedChange> ended, List<EndedChange> produced) {}

    /**
     * As {@link #of(String, Set, Instant, Instant)}, and each work item of {@code produced} that asked for a change and
     * that the user may see, ending when its entry says. Each context is still asked once for all of them.
     */
    public Ends of(String user, Set<String> asked, Instant from, Instant until, List<EndedWork> produced) {
        var visible = VisibleProjects.of(projects.accessOf(user), asked);
        var ended = history.ended(from, until).stream()
                .collect(Collectors.toMap(EndedWork::workItemId, Function.identity(), (first, _) -> first));
        var reached = produced.stream().collect(Collectors.toMap(EndedWork::workItemId, Function.identity()));
        var all = new java.util.HashSet<>(ended.keySet());
        all.addAll(reached.keySet());
        var found = workItems.changes(all, visible);
        var lookups = lookups(found);
        return new Ends(collect(ended, found, lookups), collect(reached, found, lookups));
    }

    /** Those of these work items that ended and asked for a change, whoever may see them. */
    public List<EndedChange> of(List<EndedWork> ended) {
        var byId = ended.stream().collect(Collectors.toMap(EndedWork::workItemId, Function.identity()));
        return collect(byId, workItems.changes(byId.keySet(), Optional.empty()));
    }

    private List<EndedChange> collect(Map<WorkItemId, EndedWork> ended, List<ChangeWork> found) {
        return collect(ended, found, lookups(found));
    }

    private record Lookups(
            Set<WorkItemId> returned,
            Map<WorkItemId, PullRequestOutcome> outcomes,
            Map<WorkItemId, RunCosts.Cost> spent,
            Map<WorkItemId, MergeReview> reviews) {}

    private Lookups lookups(List<ChangeWork> found) {
        var ids = found.stream().map(ChangeWork::id).toList();
        return new Lookups(
                Set.copyOf(gates.returned(ids)), delivery.outcomes(ids), costs.ofWorkItems(ids), samples.of(ids));
    }

    private List<EndedChange> collect(
            Map<WorkItemId, EndedWork> ended, List<ChangeWork> found, Lookups lookups) {
        return found.stream()
                .filter(work -> ended.containsKey(work.id()))
                .map(work -> {
                    var end = ended.get(work.id());
                    var cost = lookups.spent().get(work.id());
                    return new EndedChange(
                            work,
                            end.at(),
                            end.done(),
                            lookups.returned().contains(work.id()),
                            pullRequest(lookups.outcomes().get(work.id()), lookups.reviews().get(work.id())),
                            cost == null ? Cost.NONE : new Cost(cost.costUsd(), cost.complete()));
                })
                .toList();
    }

    /** A merge by the factory whose review is not recorded yet counts as one that nobody has reviewed. */
    private static PullRequest pullRequest(PullRequestOutcome outcome, MergeReview review) {
        return outcome == null
                ? PullRequest.NONE
                : new PullRequest(
                        Ending.valueOf(outcome.ending().name()),
                        outcome.returnedByReview(),
                        outcome.peopleCommitted(),
                        outcome.url(),
                        !outcome.automatic() ? null : review == null ? MergeReview.NOT_DRAWN : review);
    }
}
