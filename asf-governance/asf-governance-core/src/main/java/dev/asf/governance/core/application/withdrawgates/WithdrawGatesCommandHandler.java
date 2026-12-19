package dev.asf.governance.core.application.withdrawgates;

import dev.asf.governance.core.domain.model.Gate;
import dev.asf.governance.core.domain.model.GateStatus;
import dev.asf.governance.core.domain.port.GateRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class WithdrawGatesCommandHandler extends DomainCommandHandler<WithdrawGatesCommand> {

    private final GateRepository gates;

    public WithdrawGatesCommandHandler(GateRepository gates) {
        this.gates = gates;
    }

    @Override
    public DomainCommandResponse handle(WithdrawGatesCommand command) {
        gates.findByWorkItem(command.workItemId()).stream()
                .filter(gate -> gate.status() == GateStatus.OPEN)
                .forEach(gate -> gates.update(gate.id(), Gate::withdraw));
        return DomainCommandResponse.successResponse(command.workItemId());
    }
}
