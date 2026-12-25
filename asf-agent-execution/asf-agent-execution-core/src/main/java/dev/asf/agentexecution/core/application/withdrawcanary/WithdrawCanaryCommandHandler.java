package dev.asf.agentexecution.core.application.withdrawcanary;

import dev.asf.agentexecution.core.CanaryRejection;
import dev.asf.agentexecution.core.domain.model.CanaryStatus;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class WithdrawCanaryCommandHandler extends DomainCommandHandler<WithdrawCanaryCommand> {

    private final AgentCanaries canaries;
    private final Clock clock;

    public WithdrawCanaryCommandHandler(AgentCanaries canaries, Clock clock) {
        this.canaries = canaries;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(WithdrawCanaryCommand command) {
        if (command.reason() == null) {
            return refuse(new CanaryRejection.Invalid("reason is required"));
        }
        var found = canaries.find(command.canary()).filter(canary -> canary.role().equals(command.role()));
        if (found.isEmpty()) {
            return refuse(new CanaryRejection.NotFound());
        }
        var canary = found.get();
        if (canary.status() != CanaryStatus.RUNNING) {
            return refuse(ended());
        }
        canary.withdraw(command.actor(), command.reason(), canaries.figures(canary.id()), clock.instant());
        return canaries.end(canary) ? DomainCommandResponse.successResponse(canary.id()) : refuse(ended());
    }

    private static CanaryRejection ended() {
        return new CanaryRejection.Refused("The canary has ended already");
    }

    private static DomainCommandResponse refuse(CanaryRejection rejection) {
        return DomainCommandResponse.failResponse(rejection);
    }
}
