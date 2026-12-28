package dev.asf.governance.core.application.findrecordedrisks;

import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.port.RiskAssessmentRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Map;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindRecordedRisksQueryHandler
        extends DomainQueryHandler<FindRecordedRisksQuery, Map<WorkItemId, RiskAssessment>> {

    private final RiskAssessmentRepository assessments;

    public FindRecordedRisksQueryHandler(RiskAssessmentRepository assessments) {
        this.assessments = assessments;
    }

    @Override
    public DomainQueryResponse<Map<WorkItemId, RiskAssessment>> handle(FindRecordedRisksQuery query) {
        if (query.workItemIds().isEmpty()) {
            return DomainQueryResponse.sucessResponse(Map.of());
        }
        return DomainQueryResponse.sucessResponse(assessments.latest(query.workItemIds()).stream()
                .filter(assessment -> assessment.policyVersion() != null)
                .collect(Collectors.toMap(RiskAssessment::workItemId, assessment -> assessment)));
    }
}
