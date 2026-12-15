package dev.asf.governance.persistence.riskassessment;

import dev.asf.governance.core.domain.model.Risk;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.function.Function;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
class RiskAssessmentJPAToRiskAssessmentMapper implements Function<RiskAssessmentJPA, RiskAssessment> {

    private final JsonMapper json;

    RiskAssessmentJPAToRiskAssessmentMapper(JsonMapper json) {
        this.json = json;
    }

    @Override
    public RiskAssessment apply(RiskAssessmentJPA jpa) {
        return jpa == null
                ? null
                : new RiskAssessment(
                        new RunId(jpa.runId),
                        new WorkItemId(jpa.workItemId),
                        json.readValue(jpa.risk, Risk.class),
                        jpa.assessedAt);
    }
}
