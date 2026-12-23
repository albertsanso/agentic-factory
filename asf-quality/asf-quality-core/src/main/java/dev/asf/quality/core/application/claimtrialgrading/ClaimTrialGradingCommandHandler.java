package dev.asf.quality.core.application.claimtrialgrading;

import dev.asf.quality.core.TrialClaim;
import dev.asf.quality.core.domain.port.EvaluationRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Takes one trial that waits, or whose grading stopped with the process that did it. */
public class ClaimTrialGradingCommandHandler extends DomainCommandHandler<ClaimTrialGradingCommand> {

    private final EvaluationRepository evaluations;
    private final Duration lease;
    private final Clock clock;

    public ClaimTrialGradingCommandHandler(EvaluationRepository evaluations, Duration lease, Clock clock) {
        this.evaluations = evaluations;
        this.lease = lease;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ClaimTrialGradingCommand command) {
        for (var evaluation : evaluations.running()) {
            var claimed = new AtomicReference<UUID>();
            var now = clock.instant();
            evaluations.update(evaluation.id(), e -> {
                var trial = e.claimGrading(now, now.plus(lease));
                trial.ifPresent(t -> claimed.set(t.run()));
                return trial.isPresent();
            });
            if (claimed.get() != null) {
                return DomainCommandResponse.successResponse(new TrialClaim(evaluation.id(), claimed.get()));
            }
        }
        return DomainCommandResponse.failResponse("No trial waits to be graded");
    }
}
