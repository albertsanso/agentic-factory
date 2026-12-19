package dev.asf.governance.core.application.assessrisk;

import dev.asf.agentexecution.api.StageResults;
import dev.asf.governance.core.RiskAssessor;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.port.RiskAssessmentRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class AssessRiskCommandHandler extends DomainCommandHandler<AssessRiskCommand> {

    private final RiskAssessmentRepository assessments;
    private final StageResults results;
    private final RiskAssessor assessor;
    private final Clock clock;

    public AssessRiskCommandHandler(
            RiskAssessmentRepository assessments, StageResults results, RiskAssessor assessor, Clock clock) {
        this.assessments = assessments;
        this.results = results;
        this.assessor = assessor;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(AssessRiskCommand command) {
        var assessment = assessments.find(command.runId()).orElseGet(() -> assess(command));
        return DomainCommandResponse.successResponse(assessment.tier());
    }

    private RiskAssessment assess(AssessRiskCommand command) {
        var collected = results.of(command.workItemId());
        return assessments.insertIfAbsent(new RiskAssessment(
                command.runId(),
                command.workItemId(),
                assessor.assess(collected.changes(), collected.claim()),
                clock.instant()));
    }
}
