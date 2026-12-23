package dev.asf.governance.core.application.opengate;

import dev.asf.platform.kernel.Patch;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.Specification;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.governance.core.domain.model.Evidence;
import dev.asf.governance.core.domain.model.Gate;
import dev.asf.governance.core.domain.model.GateSubject;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.governance.core.domain.port.RiskAssessmentRepository;
import dev.asf.quality.api.VerificationRecords;
import dev.asf.workmanagement.api.WorkItemApi;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Copies the evidence into the new gate. The run must have been assessed. A gate is about a specification if its run
 * wrote one, whatever the workflow definition says: the exception to the separation of duties rests on that alone.
 */
public class OpenGateCommandHandler extends DomainCommandHandler<OpenGateCommand> {

    private final GateRepository gates;
    private final RiskAssessmentRepository assessments;
    private final StageResults results;
    private final WorkItemApi workItems;
    private final VerificationRecords verifications;
    private final Clock clock;

    public OpenGateCommandHandler(
            GateRepository gates,
            RiskAssessmentRepository assessments,
            StageResults results,
            WorkItemApi workItems,
            VerificationRecords verifications,
            Clock clock) {
        this.gates = gates;
        this.assessments = assessments;
        this.results = results;
        this.workItems = workItems;
        this.verifications = verifications;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(OpenGateCommand command) {
        if (gates.find(command.gateId()).isEmpty()) {
            var assessment = assessments.find(command.runId()).orElseThrow();
            var specifications = results.specifications(command.workItemId());
            var written = specifications.stream()
                    .filter(specification -> specification.runId().equals(command.runId()))
                    .reduce((_, later) -> later);
            var subject = written.isPresent() ? GateSubject.SPECIFICATION : GateSubject.CHANGE;
            var collected = results.of(command.workItemId());
            gates.insertIfAbsent(Gate.open(
                    command.gateId(),
                    command.workItemId(),
                    command.stage(),
                    command.runId(),
                    workItems.find(command.workItemId()).orElseThrow().requester(),
                    assessment.tier(),
                    command.roles(),
                    subject,
                    // Without any collected change there is still a digest to name in a decision.
                    written.map(Specification::sha256)
                            .orElseGet(() -> collected
                                    .changes()
                                    .orElse(new CodeChange("", Patch.of(new byte[0])))
                                    .digest()),
                    written.map(specification -> Evidence.of(assessment.risk(), specification))
                            .orElseGet(() -> Evidence.of(
                                    assessment.risk(),
                                    collected.reports(),
                                    verifications.latest(command.workItemId()),
                                    specifications.isEmpty() ? null : specifications.getLast())),
                    clock.instant()));
        }
        return DomainCommandResponse.successResponse(command.gateId());
    }
}
