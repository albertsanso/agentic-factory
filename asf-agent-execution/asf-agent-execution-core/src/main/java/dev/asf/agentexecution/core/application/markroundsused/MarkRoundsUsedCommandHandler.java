package dev.asf.agentexecution.core.application.markroundsused;

import dev.asf.agentexecution.core.domain.port.AgentPinRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class MarkRoundsUsedCommandHandler extends DomainCommandHandler<MarkRoundsUsedCommand> {

    private final AgentPinRepository pins;
    private final Clock clock;

    public MarkRoundsUsedCommandHandler(AgentPinRepository pins, Clock clock) {
        this.pins = pins;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(MarkRoundsUsedCommand command) {
        pins.markRoundsUsed(command.workItemId(), command.roles(), clock.instant());
        return DomainCommandResponse.successResponse(command.workItemId());
    }
}
