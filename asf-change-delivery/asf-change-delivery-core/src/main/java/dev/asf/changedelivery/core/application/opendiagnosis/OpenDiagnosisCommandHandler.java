package dev.asf.changedelivery.core.application.opendiagnosis;

import dev.asf.changedelivery.core.domain.model.BuildDiagnosis;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.DiagnosisRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class OpenDiagnosisCommandHandler extends DomainCommandHandler<OpenDiagnosisCommand> {

    private final DiagnosisRepository diagnoses;
    private final DeliveryTargets targets;
    private final Clock clock;

    public OpenDiagnosisCommandHandler(DiagnosisRepository diagnoses, DeliveryTargets targets, Clock clock) {
        this.diagnoses = diagnoses;
        this.targets = targets;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(OpenDiagnosisCommand command) {
        var target = targets.find(command.repository()).orElse(null);
        if (target == null) {
            return DomainCommandResponse.failResponse("Not configured: " + command.repository());
        }
        var diagnosis = command.number() != null
                ? BuildDiagnosis.ofPullRequest(
                        command.workItemId(), command.repository(), target.github(), command.number(), command.url(),
                        command.commit(), clock.instant())
                : BuildDiagnosis.ofBranch(
                        command.workItemId(), command.repository(), target.github(), command.branch(),
                        command.commit(), command.sinceCommit(), clock.instant());
        return diagnoses.insertUnlessInProgress(diagnosis)
                .map(DomainCommandResponse::failResponse)
                .orElseGet(() -> DomainCommandResponse.successResponse(command.workItemId()));
    }
}
