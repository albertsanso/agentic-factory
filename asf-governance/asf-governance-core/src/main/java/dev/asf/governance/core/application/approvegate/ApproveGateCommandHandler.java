package dev.asf.governance.core.application.approvegate;

import dev.asf.governance.core.GateRejectedException;
import dev.asf.governance.core.GateRejection;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.governance.core.domain.port.GateRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Fails with a {@link GateRejection} if the decision is refused. */
public class ApproveGateCommandHandler extends DomainCommandHandler<ApproveGateCommand> {

    private final GateRepository gates;
    private final Approvers approvers;
    private final Clock clock;

    public ApproveGateCommandHandler(GateRepository gates, Approvers approvers, Clock clock) {
        this.gates = gates;
        this.approvers = approvers;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ApproveGateCommand command) {
        var roles = approvers.rolesOf(command.approver());
        try {
            return gates.update(
                            command.gateId(),
                            gate -> gate.approve(
                            command.approver(), roles, command.role(), command.change(), clock.instant()))
                    ? DomainCommandResponse.successResponse(command.gateId())
                    : DomainCommandResponse.failResponse(GateRejection.NOT_FOUND);
        } catch (GateRejectedException e) {
            return DomainCommandResponse.failResponse(e.rejection());
        }
    }
}
