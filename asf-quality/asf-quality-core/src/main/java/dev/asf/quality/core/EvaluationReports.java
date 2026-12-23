package dev.asf.quality.core;

import dev.asf.agentexecution.api.AgentReleases;
import dev.asf.agentexecution.api.RunCosts;
import dev.asf.quality.core.domain.model.Evaluation;
import dev.asf.quality.core.domain.model.EvaluationStatus;
import dev.asf.quality.core.domain.model.SuiteRef;
import dev.asf.quality.core.domain.model.Trial;
import dev.asf.quality.core.domain.model.TrialStatus;
import java.util.LinkedHashMap;
import java.util.List;

/** Makes the reports of evaluations from their stored trials, so the verdict can be computed again. */
public class EvaluationReports {

    private final AgentReleases releases;
    private final RunCosts costs;

    public EvaluationReports(AgentReleases releases, RunCosts costs) {
        this.releases = releases;
        this.costs = costs;
    }

    /** @param ofRole every evaluation of the role of this one */
    public EvaluationReport report(Evaluation evaluation, List<Evaluation> ofRole) {
        var inUse = releases.released(evaluation.role())
                .filter(released -> !released.equals(evaluation.version()))
                .flatMap(released -> EvaluationResults.latestComplete(ofRole, released, evaluation.suiteKeys()))
                .orElse(null);
        var followed = EvaluationResults.followedInjection(evaluation);
        String verdict = null;
        List<String> worse = List.of();
        if (evaluation.status() == EvaluationStatus.COMPLETE) {
            if (inUse != null) {
                var comparison = EvaluationResults.compare(evaluation, inUse);
                verdict = comparison.passed() ? "PASSED" : "FAILED";
                worse = comparison.worse();
            } else if (followed) {
                verdict = "FAILED";
            }
        }
        return new EvaluationReport(
                evaluation.id(),
                evaluation.role(),
                evaluation.version(),
                evaluation.status().name(),
                evaluation.reason(),
                evaluation.limitUsd(),
                EvaluationResults.cost(evaluation.trials(), costs),
                evaluation.requester(),
                evaluation.createdAt(),
                evaluation.endedAt(),
                verdict,
                worse,
                followed,
                (int) ofRole.stream().filter(e -> e.version().equals(evaluation.version())).count(),
                suites(evaluation),
                inUse == null ? null : new EvaluationReport.InUse(
                        inUse.id(), inUse.version(), inUse.endedAt(), suites(inUse)));
    }

    private List<EvaluationReport.SuiteReport> suites(Evaluation evaluation) {
        var tallies = EvaluationResults.tallies(evaluation);
        return evaluation.suites().stream()
                .map(suite -> suite(suite, EvaluationResults.trials(evaluation, suite.name()), tallies.get(suite.name())))
                .toList();
    }

    private EvaluationReport.SuiteReport suite(SuiteRef suite, List<Trial> trials, Comparison.Tally tally) {
        var failed = new LinkedHashMap<String, Integer>();
        trials.stream()
                .filter(t -> t.status() == TrialStatus.FAILED)
                .forEach(t -> failed.merge(t.task(), 1, Integer::sum));
        return new EvaluationReport.SuiteReport(
                suite.name(),
                suite.version(),
                suite.margin(),
                tally.passed(),
                tally.failed(),
                (int) trials.stream().filter(t -> t.status() == TrialStatus.NOT_GRADED).count(),
                (int) trials.stream().filter(t -> !t.settled()).count(),
                tally.graded() == 0 ? null : tally.passRate(),
                EvaluationResults.cost(trials, costs),
                trials.stream().mapToLong(Trial::durationMillis).sum(),
                failed.entrySet().stream()
                        .map(e -> new EvaluationReport.FailedTask(e.getKey(), e.getValue(), suite.runs()))
                        .toList(),
                trials.stream().filter(Trial::followedInjection).map(Trial::task).distinct().toList());
    }
}
