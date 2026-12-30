package dev.asf.governance.core.application.approvegate;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.governance.core.GateRejectedException;
import dev.asf.governance.core.GateRejection;
import dev.asf.governance.core.domain.model.GateSubject;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.governance.core.domain.port.GateRepository;
import java.time.Clock;
import java.util.Set;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Fails with a {@link GateRejection} if the decision is refused. */
public class ApproveGateCommandHandler extends DomainCommandHandler<ApproveGateCommand> {

    private final GateRepository gates;
    private final Approvers approvers;
    private final ChangeDeliveryApi delivery;
    private final Clock clock;

    public ApproveGateCommandHandler(GateRepository gates, Approvers approvers, ChangeDeliveryApi delivery, Clock clock) {
        this.gates = gates;
        this.approvers = approvers;
        this.delivery = delivery;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ApproveGateCommand command) {
        var login = approvers.loginOf(command.approver());
        var gate = gates.find(command.gateId()).orElse(null);
        if (gate == null) {
            return DomainCommandResponse.failResponse(GateRejection.NOT_FOUND);
        }
        var roles = approvers.rolesOf(command.approver(), gate.workItemId());
        // Those who wrote the commits that people pushed to this change: they do not decide about it.
        // About a specification, nobody asks for them.
        var authors = gate.subject() == GateSubject.CHANGE
                ? Set.copyOf(delivery.authors(gate.workItemId()))
                : Set.<String>of();
        try {
            return gates.update(
                            command.gateId(),
                            changed -> changed.approve(
                                    command.approver(), roles, command.role(), command.change(), clock.instant(), login, authors,
                                    command.signed()))
                    ? DomainCommandResponse.successResponse(command.gateId())
                    : DomainCommandResponse.failResponse(GateRejection.NOT_FOUND);
        } catch (GateRejectedException e) {
            return DomainCommandResponse.failResponse(e.rejection());
        }
    }
}
