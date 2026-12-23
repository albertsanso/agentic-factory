package dev.asf.governance.core.application.findtiers;

import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.port.RiskAssessmentRepository;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Map;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindTiersQueryHandler extends DomainQueryHandler<FindTiersQuery, Map<WorkItemId, RiskTier>> {

    private final RiskAssessmentRepository assessments;

    public FindTiersQueryHandler(RiskAssessmentRepository assessments) {
        this.assessments = assessments;
    }

    @Override
    public DomainQueryResponse<Map<WorkItemId, RiskTier>> handle(FindTiersQuery query) {
        if (query.workItemIds().isEmpty()) {
            return DomainQueryResponse.sucessResponse(Map.of());
        }
        return DomainQueryResponse.sucessResponse(assessments.latest(query.workItemIds()).stream()
                .collect(Collectors.toMap(RiskAssessment::workItemId, RiskAssessment::tier)));
    }
}
