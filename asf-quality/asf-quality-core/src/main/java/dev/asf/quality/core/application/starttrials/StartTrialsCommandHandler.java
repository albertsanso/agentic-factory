package dev.asf.quality.core.application.starttrials;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.api.RunCosts;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.core.EvaluationResults;
import dev.asf.quality.core.SuiteCatalogue;
import dev.asf.quality.core.domain.model.Evaluation;
import dev.asf.quality.core.domain.model.Suite;
import dev.asf.quality.core.domain.model.SuiteTask;
import dev.asf.quality.core.domain.model.Trial;
import dev.asf.quality.core.domain.model.TrialStatus;
import dev.asf.quality.core.domain.port.EvaluationRepository;
import dev.asf.quality.core.domain.port.TrialStages;
import java.time.Clock;
import java.util.stream.Collectors;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Requests the runs of waiting trials, so that at most so many run at a time, and none for an evaluation whose cost
 * reached its limit. An evaluation whose suite versions are gone ends as incomplete.
 */
public class StartTrialsCommandHandler extends DomainCommandHandler<StartTrialsCommand> {

    private final EvaluationRepository evaluations;
    private final SuiteCatalogue suites;
    private final RunApi runs;
    private final RunCosts costs;
    private final TrialStages stages;
    private final Clock clock;

    public StartTrialsCommandHandler(
            EvaluationRepository evaluations,
            SuiteCatalogue suites,
            RunApi runs,
            RunCosts costs,
            TrialStages stages,
            Clock clock) {
        this.evaluations = evaluations;
        this.suites = suites;
        this.runs = runs;
        this.costs = costs;
        this.stages = stages;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(StartTrialsCommand command) {
        var running = evaluations.running();
        var busy = running.stream()
                .flatMap(e -> e.trials().stream())
                .filter(t -> t.status() == TrialStatus.RUNNING)
                .count();
        int started = 0;
        for (var evaluation : running) {
            var current = suites.current(evaluation.role());
            var keys = current.stream().map(s -> s.ref().key()).collect(Collectors.toSet());
            if (!keys.equals(evaluation.suiteKeys())) {
                evaluations.update(evaluation.id(), e -> e.abandon(
                        "The suites of the role changed: ask again for an evaluation", clock.instant()));
                continue;
            }
            for (var trial : evaluation.trials()) {
                if (busy >= command.parallelism()) {
                    return DomainCommandResponse.successResponse(started);
                }
                if (trial.status() != TrialStatus.WAITING) {
                    continue;
                }
                if (EvaluationResults.cost(evaluation.trials(), costs).compareTo(evaluation.limitUsd()) >= 0) {
                    break;
                }
                start(evaluation, trial, current.stream()
                        .filter(suite -> suite.name().equals(trial.suite()))
                        .findFirst()
                        .orElseThrow());
                busy++;
                started++;
            }
        }
        return DomainCommandResponse.successResponse(started);
    }

    private void start(Evaluation evaluation, Trial trial, Suite suite) {
        var task = task(suite, trial.task());
        runs.requestTrial(
                new RunId(trial.run()),
                new AgentTask(
                        new WorkItemId(trial.run()),
                        stages.of(evaluation.role()),
                        evaluation.role(),
                        task.repository(),
                        task.instructions()),
                evaluation.version(),
                task.commit());
        var marked = evaluations.update(evaluation.id(), e -> e.started(trial.run()));
        // Stopped meanwhile: the run was requested for nobody.
        if (!marked && evaluations.find(evaluation.id())
                .filter(e -> e.status() != dev.asf.quality.core.domain.model.EvaluationStatus.RUNNING)
                .isPresent()) {
            runs.cancel(new WorkItemId(trial.run()));
        }
    }

    private static SuiteTask task(Suite suite, String name) {
        return suite.tasks().stream()
                .filter(task -> task.name().equals(name))
                .findFirst()
                .orElseThrow();
    }
}
