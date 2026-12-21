package dev.asf.quality.core.application.renewverification;

import dev.asf.quality.core.domain.port.VerificationRepository;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RenewVerificationCommandHandler extends DomainCommandHandler<RenewVerificationCommand> {

    private final VerificationRepository verifications;
    private final Duration lease;
    private final Clock clock;

    public RenewVerificationCommandHandler(VerificationRepository verifications, Duration lease, Clock clock) {
        this.verifications = verifications;
        this.lease = lease;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(RenewVerificationCommand command) {
        verifications.update(
                command.verificationId(),
                verification -> verification.renew(command.attempt(), clock.instant().plus(lease)));
        return DomainCommandResponse.successResponse(command.verificationId());
    }
}
