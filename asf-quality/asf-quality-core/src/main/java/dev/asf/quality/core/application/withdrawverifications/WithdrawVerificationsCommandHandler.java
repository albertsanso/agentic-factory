package dev.asf.quality.core.application.withdrawverifications;

import dev.asf.quality.core.domain.model.Verification;
import dev.asf.quality.core.domain.port.VerificationRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class WithdrawVerificationsCommandHandler extends DomainCommandHandler<WithdrawVerificationsCommand> {

    private final VerificationRepository verifications;

    public WithdrawVerificationsCommandHandler(VerificationRepository verifications) {
        this.verifications = verifications;
    }

    @Override
    public DomainCommandResponse handle(WithdrawVerificationsCommand command) {
        verifications.updateUnfinished(command.workItemId(), Verification::withdraw);
        return DomainCommandResponse.successResponse(command.workItemId());
    }
}
