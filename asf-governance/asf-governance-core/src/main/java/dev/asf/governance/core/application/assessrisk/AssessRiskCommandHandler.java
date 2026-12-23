package dev.asf.governance.core.application.assessrisk;

import dev.asf.agentexecution.api.StageResults;
import dev.asf.governance.core.RiskAssessor;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.port.PolicyRepository;
import dev.asf.governance.core.domain.port.RiskAssessmentRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class AssessRiskCommandHandler extends DomainCommandHandler<AssessRiskCommand> {

    private final RiskAssessmentRepository assessments;
    private final StageResults results;
    private final PolicyRepository policies;
    private final RiskAssessor assessor;
    private final Clock clock;

    public AssessRiskCommandHandler(
            RiskAssessmentRepository assessments,
            StageResults results,
            PolicyRepository policies,
            RiskAssessor assessor,
            Clock clock) {
        this.assessments = assessments;
        this.results = results;
        this.policies = policies;
        this.assessor = assessor;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(AssessRiskCommand command) {
        var assessment = assessments.find(command.runId()).orElseGet(() -> assess(command));
        return DomainCommandResponse.successResponse(assessment);
    }

    private RiskAssessment assess(AssessRiskCommand command) {
        // Read each time, so that an activation applies without a restart.
        var policy = policies.active()
                .orElseThrow(() -> new IllegalStateException("No policy version is active"))
                .policy();
        var collected = results.of(command.workItemId());
        var assessed = assessor.assess(policy, collected.changes(), collected.claim());
        return assessments.insertIfAbsent(new RiskAssessment(
                command.runId(),
                command.workItemId(),
                assessed.risk(),
                policy.version(),
                assessed.requiredRoles(),
                clock.instant()));
    }
}
