package dev.asf.quality.core.application.requestverification;

import dev.asf.quality.core.domain.model.Verification;
import dev.asf.quality.core.domain.port.VerificationRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RequestVerificationCommandHandler extends DomainCommandHandler<RequestVerificationCommand> {

    private final VerificationRepository verifications;
    private final Clock clock;

    public RequestVerificationCommandHandler(VerificationRepository verifications, Clock clock) {
        this.verifications = verifications;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(RequestVerificationCommand command) {
        verifications.insertIfAbsent(Verification.request(
                command.verificationId(),
                command.workItemId(),
                command.runId(),
                command.stage(),
                command.criteria(),
                clock.instant()));
        return DomainCommandResponse.successResponse(command.verificationId());
    }
}
