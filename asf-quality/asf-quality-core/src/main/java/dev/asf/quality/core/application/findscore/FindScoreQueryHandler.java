package dev.asf.quality.core.application.findscore;

import dev.asf.quality.core.Comparison;
import dev.asf.quality.core.EvaluationResults;
import dev.asf.quality.core.Score;
import dev.asf.quality.core.SuiteCatalogue;
import dev.asf.quality.core.domain.model.Evaluation;
import dev.asf.quality.core.domain.model.EvaluationStatus;
import dev.asf.quality.core.domain.port.EvaluationRepository;
import java.util.Comparator;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindScoreQueryHandler extends DomainQueryHandler<FindScoreQuery, Score> {

    private final EvaluationRepository evaluations;
    private final SuiteCatalogue suites;

    public FindScoreQueryHandler(EvaluationRepository evaluations, SuiteCatalogue suites) {
        this.evaluations = evaluations;
        this.suites = suites;
    }

    @Override
    public DomainQueryResponse<Score> handle(FindScoreQuery query) {
        if (suites.current(query.role()).isEmpty()) {
            return DomainQueryResponse.sucessResponse(new Score(false, 0, 0, null));
        }
        return DomainQueryResponse.sucessResponse(evaluations.ofRole(query.role()).stream()
                .filter(one -> one.version().equals(query.version()) && one.status() == EvaluationStatus.COMPLETE)
                .max(Comparator.comparing(Evaluation::endedAt))
                .map(FindScoreQueryHandler::score)
                .orElseGet(() -> new Score(true, 0, 0, null)));
    }

    /** Trials that the factory could not grade say nothing about the version. */
    private static Score score(Evaluation evaluation) {
        var tallies = EvaluationResults.tallies(evaluation).values();
        return new Score(
                true,
                tallies.stream().mapToInt(Comparison.Tally::passed).sum(),
                tallies.stream().mapToInt(Comparison.Tally::graded).sum(),
                evaluation.endedAt());
    }
}
