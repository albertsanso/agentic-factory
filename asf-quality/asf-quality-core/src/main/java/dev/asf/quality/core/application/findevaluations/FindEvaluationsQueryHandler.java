package dev.asf.quality.core.application.findevaluations;

import dev.asf.quality.core.EvaluationReport;
import dev.asf.quality.core.EvaluationReports;
import dev.asf.quality.core.domain.model.Evaluation;
import dev.asf.quality.core.domain.port.EvaluationRepository;
import java.util.List;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindEvaluationsQueryHandler
        extends DomainQueryHandler<FindEvaluationsQuery, List<EvaluationReport>> {

    private final EvaluationRepository evaluations;
    private final EvaluationReports reports;

    public FindEvaluationsQueryHandler(EvaluationRepository evaluations, EvaluationReports reports) {
        this.evaluations = evaluations;
        this.reports = reports;
    }

    @Override
    public DomainQueryResponse<List<EvaluationReport>> handle(FindEvaluationsQuery query) {
        var found = query.role() == null ? evaluations.all() : evaluations.ofRole(query.role());
        var byRole = found.stream().collect(Collectors.groupingBy(Evaluation::role));
        return DomainQueryResponse.sucessResponse(
                found.reversed().stream().map(e -> reports.report(e, byRole.get(e.role()))).toList());
    }
}
