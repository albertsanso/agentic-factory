package dev.asf.governance.core.application;

import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.port.RiskAssessmentRepository;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class InMemoryAssessments implements RiskAssessmentRepository {

    private final Map<RunId, RiskAssessment> stored = new LinkedHashMap<>();

    @Override
    public Optional<RiskAssessment> find(RunId runId) {
        return Optional.ofNullable(stored.get(runId));
    }

    @Override
    public RiskAssessment insertIfAbsent(RiskAssessment assessment) {
        stored.putIfAbsent(assessment.runId(), assessment);
        return stored.get(assessment.runId());
    }

    @Override
    public Optional<RiskAssessment> latest(WorkItemId workItemId) {
        return stored.values().stream()
                .filter(assessment -> assessment.workItemId().equals(workItemId))
                .max(Comparator.comparing(RiskAssessment::assessedAt));
    }

    @Override
    public List<RiskAssessment> latest(Collection<WorkItemId> workItemIds) {
        return workItemIds.stream().flatMap(id -> latest(id).stream()).toList();
    }

    @Override
    public List<RiskAssessment> mostRecent(int limit) {
        return stored.values().stream()
                .map(RiskAssessment::workItemId)
                .distinct()
                .flatMap(id -> latest(id).stream())
                .sorted(Comparator.comparing(RiskAssessment::assessedAt).reversed())
                .limit(limit)
                .toList();
    }
}
