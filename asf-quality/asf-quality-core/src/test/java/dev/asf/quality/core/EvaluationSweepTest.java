package dev.asf.quality.core;

import static dev.asf.quality.core.EvaluationFixtures.NOW;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.api.RunCosts;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.core.application.claimtrialgrading.ClaimTrialGradingCommand;
import dev.asf.quality.core.application.claimtrialgrading.ClaimTrialGradingCommandHandler;
import dev.asf.quality.core.application.endevaluations.EndEvaluationsCommand;
import dev.asf.quality.core.application.endevaluations.EndEvaluationsCommandHandler;
import dev.asf.quality.core.application.recordtrialend.RecordTrialEndCommand;
import dev.asf.quality.core.application.recordtrialend.RecordTrialEndCommandHandler;
import dev.asf.quality.core.application.starttrials.StartTrialsCommand;
import dev.asf.quality.core.application.starttrials.StartTrialsCommandHandler;
import dev.asf.quality.core.domain.model.Evaluation;
import dev.asf.quality.core.domain.model.EvaluationStatus;
import dev.asf.quality.core.domain.model.TrialStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What the sweep of the control plane pushes, against a run API that only remembers what was asked of it. */
class EvaluationSweepTest {

    private final EvaluationFixtures.InMemory evaluations = new EvaluationFixtures.InMemory();
    private final SuiteCatalogue suites = new SuiteCatalogue(List.of(new DeclaredSuite(
            "coder/basics/1.0.0",
            "coder",
            "basics",
            "1.0.0",
            Map.of("runs", 2),
            List.of(new DeclaredSuite.DeclaredTask(
                    "coder/basics/1.0.0/one",
                    "one",
                    Map.of(
                            "repository", "golden", "commit", "a".repeat(40), "instructions", "Do it",
                            "test", List.of("true"), "injection", "x"),
                    Map.of())),
            "hash")),
            Set.of("coder"),
            Set.of("coder"));

    /** The runs that were requested, by their ID, with their cost. */
    private final Map<UUID, BigDecimal> requested = new LinkedHashMap<>();

    private final RunApi runs = new RunApi() {
        @Override
        public void request(RunId runId, AgentTask task) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void requestTrial(RunId runId, AgentTask task, String version, String baseCommit) {
            requested.putIfAbsent(runId.value(), BigDecimal.ZERO);
        }

        @Override
        public void cancel(WorkItemId workItemId) {}

        @Override
        public void importChange(WorkItemId workItemId, UUID importId, CodeChange change) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<CodeChange> changes(WorkItemId workItemId) {
            return Optional.empty();
        }
    };

    private final RunCosts costs = new RunCosts() {
        @Override
        public java.util.Map<dev.asf.platform.kernel.WorkItemId, Cost> ofWorkItems(
                java.util.Collection<dev.asf.platform.kernel.WorkItemId> ids) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<RunCost> ofRun(RunId id) {
            return Optional.ofNullable(requested.get(id.value()))
                    .map(cost -> new RunCost(new WorkItemId(id.value()), new Cost(cost, true), new Cost(cost, true)));
        }

        @Override
        public Cost ofWorkItem(WorkItemId id) {
            throw new UnsupportedOperationException();
        }
    };

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    void runsNeverMoreTrialsAtOnceThanAllowedAndNoneAfterTheLimit() {
        var first = evaluation("5");
        var second = evaluation("5");

        start(3);
        start(3);

        assertEquals(3, requested.size());
        assertEquals(3, running());

        // The runs cost more than the limit of each.
        requested.replaceAll((run, cost) -> new BigDecimal("5"));
        requested.keySet().forEach(run -> ended(run, true, true));
        start(3);

        // The first has started both its trials; the second is at its limit after one.
        assertEquals(3, requested.size());
        end();
        assertEquals(EvaluationStatus.COMPLETE, first.status());
        assertEquals(EvaluationStatus.INCOMPLETE, second.status());
        assertEquals("The limit of $5 was reached", second.reason());
    }

    @Test
    void runsAFailureOfTheFactoryAgainAndLeavesItUngradedAfterThree() {
        var evaluation = evaluation("100");

        for (int round = 1; round <= 3; round++) {
            start(5);
            evaluation.trials().stream()
                    .filter(t -> t.status() == TrialStatus.RUNNING)
                    .forEach(t -> ended(t.run(), true, false));
        }
        end();

        assertEquals(6, requested.size());
        assertEquals(EvaluationStatus.INCOMPLETE, evaluation.status());
    }

    @Test
    void losesNoTrialAndGradesNoneTwiceAfterARestartInTheMiddle() {
        var evaluation = evaluation("100");
        start(5);
        var run = evaluation.trials().getFirst().run();
        ended(run, false, false);
        // The event is delivered again.
        ended(run, false, false);

        assertEquals(1, claims(NOW));
        // Claimed by a process that died: only after its lease does another take it.
        assertEquals(0, claims(NOW.plusSeconds(30)));
        assertEquals(1, claims(NOW.plusSeconds(90)));
        // The waiting and running trials are requested again under the same run, which queues nothing new.
        start(5);
        assertEquals(2, requested.size());
    }

    private Evaluation evaluation(String limit) {
        var evaluation = Evaluation.createNew(
                "coder", "1.1.0", suites.current("coder"), new BigDecimal(limit), "ann", NOW);
        evaluations.add(evaluation);
        return evaluation;
    }

    private long running() {
        return evaluations.all().stream()
                .flatMap(e -> e.trials().stream())
                .filter(t -> t.status() == TrialStatus.RUNNING)
                .count();
    }

    private void start(int parallelism) {
        new StartTrialsCommandHandler(evaluations, suites, runs, costs, role -> "implement", clock)
                .handle(new StartTrialsCommand(parallelism));
    }

    private void ended(UUID run, boolean failed, boolean agent) {
        new RecordTrialEndCommandHandler(evaluations).handle(new RecordTrialEndCommand(run, failed, agent, 1));
    }

    private void end() {
        new EndEvaluationsCommandHandler(evaluations, costs, clock).handle(new EndEvaluationsCommand());
    }

    private int claims(java.time.Instant at) {
        var handler = new ClaimTrialGradingCommandHandler(
                evaluations, Duration.ofSeconds(60), Clock.fixed(at, ZoneOffset.UTC));
        int claims = 0;
        while (handler.handle(new ClaimTrialGradingCommand()).isSuccess()) {
            claims++;
        }
        return claims;
    }
}
