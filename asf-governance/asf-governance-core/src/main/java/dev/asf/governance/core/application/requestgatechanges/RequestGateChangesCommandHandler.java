package dev.asf.governance.core.application.requestgatechanges;

import dev.asf.governance.core.GateRejectedException;
import dev.asf.governance.core.GateRejection;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.governance.core.domain.port.GateRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Fails with a {@link GateRejection} if the decision is refused. */
public class RequestGateChangesCommandHandler extends DomainCommandHandler<RequestGateChangesCommand> {

    private final GateRepository gates;
    private final Approvers approvers;
    private final Clock clock;

    public RequestGateChangesCommandHandler(GateRepository gates, Approvers approvers, Clock clock) {
        this.gates = gates;
        this.approvers = approvers;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(RequestGateChangesCommand command) {
        var roles = approvers.rolesOf(command.approver());
        try {
            return gates.update(
                            command.gateId(),
                            gate -> gate.requestChanges(
                            command.approver(),
                            roles,
                            command.role(),
                            command.change(),
                            command.comment(),
                            clock.instant()))
                    ? DomainCommandResponse.successResponse(command.gateId())
                    : DomainCommandResponse.failResponse(GateRejection.NOT_FOUND);
        } catch (GateRejectedException e) {
            return DomainCommandResponse.failResponse(e.rejection());
        }
    }
}
