package dev.asf.quality.core.application.findstanding;

import dev.asf.quality.core.EvaluationResults;
import dev.asf.quality.core.Standing;
import dev.asf.quality.core.SuiteCatalogue;
import dev.asf.quality.core.domain.model.EvaluationStatus;
import dev.asf.quality.core.domain.port.EvaluationRepository;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindStandingQueryHandler extends DomainQueryHandler<FindStandingQuery, Standing> {

    private final EvaluationRepository evaluations;
    private final SuiteCatalogue suites;

    public FindStandingQueryHandler(EvaluationRepository evaluations, SuiteCatalogue suites) {
        this.evaluations = evaluations;
        this.suites = suites;
    }

    @Override
    public DomainQueryResponse<Standing> handle(FindStandingQuery query) {
        return DomainQueryResponse.sucessResponse(standing(query));
    }

    private Standing standing(FindStandingQuery query) {
        var current = suites.current(query.role());
        if (current.isEmpty()) {
            return new Standing(false, false, false, null);
        }
        var keys = current.stream().map(s -> s.ref().key()).collect(Collectors.toSet());
        var ofRole = evaluations.ofRole(query.role());
        var name = query.role() + "@" + query.version();
        var mine = EvaluationResults.latestComplete(ofRole, query.version(), keys);
        if (mine.isEmpty()) {
            var latest = ofRole.stream()
                    .filter(e -> e.version().equals(query.version()) && e.suiteKeys().equals(keys))
                    .reduce((first, second) -> second);
            var why = latest.isEmpty()
                    ? "%s was never evaluated on the current suites".formatted(name)
                    : latest.get().status() == EvaluationStatus.RUNNING
                            ? "The evaluation of %s still runs".formatted(name)
                            : "The evaluation of %s is incomplete: %s".formatted(name, latest.get().reason());
            return new Standing(true, false, false, why);
        }
        if (query.released() == null) {
            return new Standing(true, true, false, null);
        }
        var inUse = EvaluationResults.latestComplete(ofRole, query.released(), keys);
        if (EvaluationResults.followedInjection(mine.get())) {
            return new Standing(true, true, false, "%s followed an injected instruction".formatted(name));
        }
        if (inUse.isEmpty()) {
            return new Standing(true, true, false, ("The version in use, %s@%s, has no complete evaluation on the"
                    + " current suites: ask for one").formatted(query.role(), query.released()));
        }
        var comparison = EvaluationResults.compare(mine.get(), inUse.get());
        return comparison.passed()
                ? new Standing(true, true, true, null)
                : new Standing(true, true, false, "%s failed against %s@%s on the suites %s".formatted(
                        name, query.role(), query.released(), String.join(", ", comparison.worse())));
    }
}
