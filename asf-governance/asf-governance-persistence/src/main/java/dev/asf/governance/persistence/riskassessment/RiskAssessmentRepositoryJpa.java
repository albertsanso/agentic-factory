package dev.asf.governance.persistence.riskassessment;

import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.port.RiskAssessmentRepository;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class RiskAssessmentRepositoryJpa implements RiskAssessmentRepository {

    private final RiskAssessmentRepositoryHelper helper;
    private final RiskAssessmentJPAToRiskAssessmentMapper toDomain;
    private final JsonMapper json;

    RiskAssessmentRepositoryJpa(
            RiskAssessmentRepositoryHelper helper,
            RiskAssessmentJPAToRiskAssessmentMapper toDomain,
            JsonMapper json) {
        this.helper = helper;
        this.toDomain = toDomain;
        this.json = json;
    }

    @Override
    public Optional<RiskAssessment> find(RunId runId) {
        return helper.findById(runId.value()).map(toDomain);
    }

    @Override
    @Transactional
    public RiskAssessment insertIfAbsent(RiskAssessment assessment) {
        helper.insertIfAbsent(
                assessment.runId().value(),
                assessment.workItemId().value(),
                assessment.assessedAt(),
                json.writeValueAsString(assessment.risk()),
                assessment.policyVersion() == null ? null : assessment.policyVersion().toString(),
                assessment.riskClass(),
                assessment.policyVersion() == null ? null : String.join(",", assessment.requiredRoles()));
        return find(assessment.runId()).orElseThrow();
    }

    @Override
    public Optional<RiskAssessment> latest(WorkItemId workItemId) {
        return helper.findFirstByWorkItemIdOrderByAssessedAtDesc(workItemId.value()).map(toDomain);
    }

    @Override
    public List<RiskAssessment> latest(Collection<WorkItemId> workItemIds) {
        return helper.findLatest(workItemIds.stream().map(WorkItemId::value).toList()).stream()
                .map(toDomain)
                .toList();
    }

    /** One row at a time: those from before {@code AssessedFile} hold the code of the change, up to megabytes each. */
    @Override
    public List<RiskAssessment> mostRecent(int limit) {
        return helper.findMostRecent(limit).stream()
                .flatMap(run -> helper.findById(run).stream())
                .map(toDomain)
                .toList();
    }
}
