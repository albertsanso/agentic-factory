package dev.asf.agentexecution.core.application.renewlease;

import dev.asf.agentexecution.core.domain.port.RunRepository;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RenewLeaseCommandHandler extends DomainCommandHandler<RenewLeaseCommand> {

    private final RunRepository repository;
    private final Clock clock;
    private final Duration lease;

    public RenewLeaseCommandHandler(RunRepository repository, Clock clock, Duration lease) {
        this.repository = repository;
        this.clock = clock;
        this.lease = lease;
    }

    @Override
    public DomainCommandResponse handle(RenewLeaseCommand command) {
        var until = clock.instant().plus(lease);
        return repository.update(command.runId(), run -> run.renew(command.attempt(), until))
                ? DomainCommandResponse.successResponse(command.runId())
                : DomainCommandResponse.failResponse("The claim has ended");
    }
}
