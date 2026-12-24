package dev.asf.governance.core.application.requestgatechanges;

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
public class RequestGateChangesCommandHandler extends DomainCommandHandler<RequestGateChangesCommand> {

    private final GateRepository gates;
    private final Approvers approvers;
    private final ChangeDeliveryApi delivery;
    private final Clock clock;

    public RequestGateChangesCommandHandler(GateRepository gates, Approvers approvers, ChangeDeliveryApi delivery, Clock clock) {
        this.gates = gates;
        this.approvers = approvers;
        this.delivery = delivery;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(RequestGateChangesCommand command) {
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
                            changed -> changed.requestChanges(
                                    command.approver(),
                                    roles,
                                    command.role(),
                                    command.change(),
                                    command.comment(),
                                    clock.instant(),
                                    login,
                                    authors))
                    ? DomainCommandResponse.successResponse(command.gateId())
                    : DomainCommandResponse.failResponse(GateRejection.NOT_FOUND);
        } catch (GateRejectedException e) {
            return DomainCommandResponse.failResponse(e.rejection());
        }
    }
}
