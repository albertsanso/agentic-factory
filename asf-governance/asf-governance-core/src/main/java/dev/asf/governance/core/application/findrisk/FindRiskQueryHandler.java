package dev.asf.governance.core.application.findrisk;

import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.port.RiskAssessmentRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindRiskQueryHandler extends DomainQueryHandler<FindRiskQuery, RiskAssessment> {

    private final RiskAssessmentRepository assessments;

    public FindRiskQueryHandler(RiskAssessmentRepository assessments) {
        this.assessments = assessments;
    }

    @Override
    public DomainQueryResponse<RiskAssessment> handle(FindRiskQuery query) {
        return assessments
                .latest(query.workItemId())
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
