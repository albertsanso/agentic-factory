package dev.asf.quality.core.application.acceptfinding;

import dev.asf.quality.core.AcceptRejection;
import dev.asf.quality.core.VerificationHistory;
import dev.asf.quality.core.domain.model.AcceptedFinding;
import dev.asf.quality.core.domain.model.Acceptance;
import dev.asf.quality.core.domain.port.AcceptedFindingRepository;
import dev.asf.quality.core.domain.port.SecurityApprovers;
import dev.asf.workmanagement.api.WorkItemApi;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class AcceptFindingCommandHandler extends DomainCommandHandler<AcceptFindingCommand> {

    private final AcceptedFindingRepository accepted;
    private final VerificationHistory history;
    private final SecurityApprovers approvers;
    private final WorkItemApi workItems;
    private final Clock clock;

    public AcceptFindingCommandHandler(
            AcceptedFindingRepository accepted,
            VerificationHistory history,
            SecurityApprovers approvers,
            WorkItemApi workItems,
            Clock clock) {
        this.accepted = accepted;
        this.history = history;
        this.approvers = approvers;
        this.workItems = workItems;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(AcceptFindingCommand command) {
        var workItem = workItems.find(command.workItemId()).orElse(null);
        if (workItem == null) {
            return DomainCommandResponse.failResponse(AcceptRejection.NOT_FOUND);
        }
        // The roles come from the runtime, never from the caller.
        if (!approvers.isSecurityApprover(command.actor(), command.workItemId())) {
            return DomainCommandResponse.failResponse(AcceptRejection.NOT_AN_APPROVER);
        }
        if (workItem.requester() != null && workItem.requester().equals(command.actor())) {
            return DomainCommandResponse.failResponse(AcceptRejection.REQUESTER);
        }
        if (command.reason() == null || command.reason().isBlank()) {
            return DomainCommandResponse.failResponse(AcceptRejection.NO_REASON);
        }
        var known = history.of(command.workItemId()).stream()
                .flatMap(verification -> verification.findings().stream())
                .anyMatch(finding -> command.fingerprint() != null
                        && command.fingerprint().equals(finding.fingerprint()));
        if (!known) {
            return DomainCommandResponse.failResponse(AcceptRejection.UNKNOWN_FINDING);
        }
        accepted.insertIfAbsent(AcceptedFinding.accept(
                command.workItemId(),
                command.fingerprint(),
                new Acceptance(command.actor(), command.reason().strip(), clock.instant())));
        return DomainCommandResponse.successResponse(command.fingerprint());
    }
}
