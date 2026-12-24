package dev.asf.governance.persistence.riskassessment;

import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.model.Risk;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.function.Function;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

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
                        risk(jpa.risk),
                        jpa.policyVersion == null ? null : PolicyVersion.parse(jpa.policyVersion),
                        jpa.riskClass,
                        jpa.requiredRoles == null || jpa.requiredRoles.isEmpty()
                                ? List.of()
                                : List.of(jpa.requiredRoles.split(",")),
                        jpa.assessedAt);
    }

    /**
     * For a while, rows held the text of each added and removed line where others hold their number. Such a row is
     * read by the size of its lists.
     */
    private Risk risk(String stored) {
        var risk = json.readTree(stored);
        for (var file : risk.path("files")) {
            if (file instanceof ObjectNode object) {
                countLines(object, "added", "addedLines");
                countLines(object, "removed", "removedLines");
                object.remove("created");
            }
        }
        return json.treeToValue(risk, Risk.class);
    }

    private static void countLines(ObjectNode file, String lines, String count) {
        var texts = file.remove(lines);
        if (texts != null) {
            file.put(count, texts.size());
        }
    }
}
