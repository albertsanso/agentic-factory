package dev.asf.quality.core.application.findevaluation;

import dev.asf.quality.core.EvaluationReport;
import dev.asf.quality.core.EvaluationReports;
import dev.asf.quality.core.domain.port.EvaluationRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindEvaluationQueryHandler extends DomainQueryHandler<FindEvaluationQuery, EvaluationReport> {

    private final EvaluationRepository evaluations;
    private final EvaluationReports reports;

    public FindEvaluationQueryHandler(EvaluationRepository evaluations, EvaluationReports reports) {
        this.evaluations = evaluations;
        this.reports = reports;
    }

    @Override
    public DomainQueryResponse<EvaluationReport> handle(FindEvaluationQuery query) {
        var found = evaluations.find(query.evaluationId());
        if (found.isEmpty()) {
            return DomainQueryResponse.failResponse(null);
        }
        return DomainQueryResponse.sucessResponse(
                reports.report(found.get(), evaluations.ofRole(found.get().role())));
    }
}
