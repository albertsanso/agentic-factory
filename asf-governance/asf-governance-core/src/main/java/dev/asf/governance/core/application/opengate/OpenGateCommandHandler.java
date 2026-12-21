package dev.asf.governance.core.application.opengate;

import dev.asf.platform.kernel.Patch;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.governance.core.domain.model.Evidence;
import dev.asf.governance.core.domain.model.Gate;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.governance.core.domain.port.RiskAssessmentRepository;
import dev.asf.quality.api.VerificationRecords;
import dev.asf.workmanagement.api.WorkItemApi;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Copies the evidence into the new gate. The run must have been assessed. */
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
            var collected = results.of(command.workItemId());
            gates.insertIfAbsent(Gate.open(
                    command.gateId(),
                    command.workItemId(),
                    command.stage(),
                    command.runId(),
                    workItems.find(command.workItemId()).orElseThrow().requester(),
                    assessment.tier(),
                    command.roles(),
                    // Without any collected change there is still a digest to name in a decision.
                    collected.changes().orElse(new CodeChange("", Patch.of(new byte[0]))).digest(),
                    Evidence.of(
                            assessment.risk(), collected.reports(), verifications.latest(command.workItemId())),
                    clock.instant()));
        }
        return DomainCommandResponse.successResponse(command.gateId());
    }
}
