package dev.asf.quality.core.application.renewtrialgrading;

import dev.asf.quality.core.domain.port.EvaluationRepository;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RenewTrialGradingCommandHandler extends DomainCommandHandler<RenewTrialGradingCommand> {

    private final EvaluationRepository evaluations;
    private final Duration lease;
    private final Clock clock;

    public RenewTrialGradingCommandHandler(EvaluationRepository evaluations, Duration lease, Clock clock) {
        this.evaluations = evaluations;
        this.lease = lease;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(RenewTrialGradingCommand command) {
        evaluations.update(command.evaluationId(), e -> e.renewGrading(command.run(), clock.instant().plus(lease)));
        return DomainCommandResponse.successResponse(command.run());
    }
}
