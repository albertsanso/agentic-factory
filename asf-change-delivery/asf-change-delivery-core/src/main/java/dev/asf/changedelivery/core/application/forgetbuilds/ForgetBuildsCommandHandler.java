package dev.asf.changedelivery.core.application.forgetbuilds;

import dev.asf.changedelivery.core.domain.port.BuildFailureRepository;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ForgetBuildsCommandHandler extends DomainCommandHandler<ForgetBuildsCommand> {

    static final Duration KEPT = Duration.ofDays(90);

    private final BuildFailureRepository failures;
    private final Clock clock;

    public ForgetBuildsCommandHandler(BuildFailureRepository failures, Clock clock) {
        this.failures = failures;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ForgetBuildsCommand command) {
        failures.removeFoundBefore(clock.instant().minus(KEPT));
        return DomainCommandResponse.successResponse(null);
    }
}
