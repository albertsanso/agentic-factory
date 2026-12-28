package dev.asf.projectworkflow.core;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.governance.api.RecordedRisks;
import dev.asf.governance.api.WorkHistory;
import dev.asf.workmanagement.api.RecentWork;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/** Gathers what was recorded about the work items of a workflow that ended lately, with one lookup for each kind. */
public class RecentSample {

    static final int MOST = 100;
    static final Duration AGE = Duration.ofDays(90);

    private final RecentWork work;
    private final WorkHistory history;
    private final RecordedRisks risks;
    private final RunCosts costs;
    private final Clock clock;

    public RecentSample(RecentWork work, WorkHistory history, RecordedRisks risks, RunCosts costs, Clock clock) {
        this.work = work;
        this.history = history;
        this.risks = risks;
        this.costs = costs;
        this.clock = clock;
    }

    public List<RecentComparison.Sampled> of(String workflow) {
        var ids = work.ended(workflow, clock.instant().minus(AGE), MOST);
        if (ids.isEmpty()) {
            return List.of();
        }
        var rounds = history.reworkRounds(ids);
        var assessed = risks.of(ids);
        var spent = costs.byRole(ids);
        return ids.stream()
                .map(id -> new RecentComparison.Sampled(
                        id, assessed.get(id), rounds.getOrDefault(id, 0), spent.getOrDefault(id, Map.of())))
                .toList();
    }
}
