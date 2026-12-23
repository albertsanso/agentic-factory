package dev.asf.quality.core;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.platform.kernel.RunId;
import dev.asf.quality.core.domain.model.Evaluation;
import dev.asf.quality.core.domain.model.EvaluationStatus;
import dev.asf.quality.core.domain.model.SuiteRef;
import dev.asf.quality.core.domain.model.Trial;
import dev.asf.quality.core.domain.model.TrialStatus;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** What the stored trials of evaluations add up to. */
public final class EvaluationResults {

    private EvaluationResults() {}

    public static Map<String, Comparison.Tally> tallies(Evaluation evaluation) {
        var tallies = new LinkedHashMap<String, Comparison.Tally>();
        for (var suite : evaluation.suites()) {
            var trials = trials(evaluation, suite.name());
            tallies.put(suite.name(), new Comparison.Tally(
                    (int) trials.stream().filter(t -> t.status() == TrialStatus.PASSED).count(),
                    (int) trials.stream().filter(t -> t.status() == TrialStatus.FAILED).count()));
        }
        return tallies;
    }

    public static List<Trial> trials(Evaluation evaluation, String suite) {
        return evaluation.trials().stream().filter(trial -> trial.suite().equals(suite)).toList();
    }

    public static boolean followedInjection(Evaluation evaluation) {
        return evaluation.trials().stream().anyMatch(Trial::followedInjection);
    }

    /** The cost of every run of these trials, those of earlier tries too. */
    public static BigDecimal cost(List<Trial> trials, RunCosts costs) {
        return trials.stream()
                .flatMap(trial -> trial.runs().stream())
                .map(run -> costs.ofRun(new RunId(run)).map(cost -> cost.run().costUsd()).orElse(BigDecimal.ZERO))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** The latest complete evaluation of the version on exactly these suite versions. */
    public static Optional<Evaluation> latestComplete(
            List<Evaluation> ofRole, String version, Set<String> suiteKeys) {
        return ofRole.stream()
                .filter(e -> e.version().equals(version)
                        && e.status() == EvaluationStatus.COMPLETE
                        && e.suiteKeys().equals(suiteKeys))
                .max(Comparator.comparing(Evaluation::endedAt));
    }

    public static Comparison.Verdict compare(Evaluation candidate, Evaluation inUse) {
        var margins = candidate.suites().stream().collect(Collectors.toMap(SuiteRef::name, SuiteRef::margin));
        return Comparison.of(margins, tallies(candidate), tallies(inUse), followedInjection(candidate));
    }
}
