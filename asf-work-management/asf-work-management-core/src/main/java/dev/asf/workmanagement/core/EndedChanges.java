package dev.asf.workmanagement.core;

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

    public EndedChanges(
            Projects projects,
            WorkHistory history,
            WorkFigures workItems,
            GateRecords gates,
            ChangeDeliveryApi delivery,
            RunCosts costs) {
        this.projects = projects;
        this.history = history;
        this.workItems = workItems;
        this.gates = gates;
        this.delivery = delivery;
        this.costs = costs;
    }

    /** Those from {@code from} and before {@code until}, of the projects among {@code asked} that the user may see. */
    public List<EndedChange> of(String user, Set<String> asked, Instant from, Instant until) {
        var visible = VisibleProjects.of(projects.accessOf(user), asked);
        // A work item ends once.
        var ended = history.ended(from, until).stream()
                .collect(Collectors.toMap(EndedWork::workItemId, Function.identity(), (first, _) -> first));
        return collect(ended, workItems.changes(ended.keySet(), visible));
    }

    /** Those of these work items that ended and asked for a change, whoever may see them. */
    public List<EndedChange> of(List<EndedWork> ended) {
        var byId = ended.stream().collect(Collectors.toMap(EndedWork::workItemId, Function.identity()));
        return collect(byId, workItems.changes(byId.keySet(), Optional.empty()));
    }

    private List<EndedChange> collect(Map<WorkItemId, EndedWork> ended, List<ChangeWork> found) {
        var ids = found.stream().map(ChangeWork::id).toList();
        var returned = gates.returned(ids);
        var outcomes = delivery.outcomes(ids);
        var spent = costs.ofWorkItems(ids);
        return found.stream()
                .map(work -> {
                    var end = ended.get(work.id());
                    var cost = spent.get(work.id());
                    return new EndedChange(
                            work,
                            end.at(),
                            end.done(),
                            returned.contains(work.id()),
                            pullRequest(outcomes.get(work.id())),
                            cost == null ? Cost.NONE : new Cost(cost.costUsd(), cost.complete()));
                })
                .toList();
    }

    private static PullRequest pullRequest(PullRequestOutcome outcome) {
        return outcome == null
                ? PullRequest.NONE
                : new PullRequest(
                        Ending.valueOf(outcome.ending().name()),
                        outcome.returnedByReview(),
                        outcome.peopleCommitted(),
                        outcome.url());
    }
}
