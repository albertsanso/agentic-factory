package dev.asf.governance.core.application.openactiongate;

import dev.asf.governance.core.domain.model.Evidence;
import dev.asf.governance.core.domain.model.Gate;
import dev.asf.governance.core.domain.model.GateSubject;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.workmanagement.api.WorkItemApi;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** An action on production is of the highest tier: no policy lowers who decides about it. */
public class OpenActionGateCommandHandler extends DomainCommandHandler<OpenActionGateCommand> {

    private final GateRepository gates;
    private final WorkItemApi workItems;
    private final Clock clock;

    public OpenActionGateCommandHandler(GateRepository gates, WorkItemApi workItems, Clock clock) {
        this.gates = gates;
        this.workItems = workItems;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(OpenActionGateCommand command) {
        if (gates.find(command.gateId()).isEmpty()) {
            var workItem = workItems.find(command.workItemId()).orElseThrow();
            var items = new ArrayList<Evidence.Item>();
            items.add(new Evidence.Item(
                    Evidence.Check.ACTION, Evidence.Mark.ATTENTION, command.title(), null, command.action()));
            if (command.report() != null) {
                items.add(new Evidence.Item(
                        Evidence.Check.REPORT, Evidence.Mark.ATTENTION, command.stage(), command.agentRole(),
                        command.report()));
            }
            gates.insertIfAbsent(Gate.open(
                    command.gateId(),
                    command.workItemId(),
                    command.stage(),
                    command.runId(),
                    workItem.requester(),
                    RiskTier.HIGHEST,
                    List.of(command.role()),
                    GateSubject.ACTION,
                    command.digest(),
                    new Evidence(RiskTier.HIGHEST, List.of(), items),
                    clock.instant()));
        }
        return DomainCommandResponse.successResponse(command.gateId());
    }
}
