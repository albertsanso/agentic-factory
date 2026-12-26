package dev.asf.quality.core.application.withdrawverifications;

import dev.asf.quality.core.CheckSandboxes;
import dev.asf.quality.core.SandboxCleanup;
import dev.asf.quality.core.domain.model.VerificationStatus;
import dev.asf.quality.core.domain.port.VerificationRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class WithdrawVerificationsCommandHandler extends DomainCommandHandler<WithdrawVerificationsCommand> {

    private final VerificationRepository verifications;

    private final SandboxCleanup cleanup;

    public WithdrawVerificationsCommandHandler(VerificationRepository verifications, SandboxCleanup cleanup) {
        this.verifications = verifications;
        this.cleanup = cleanup;
    }

    @Override
    public DomainCommandResponse handle(WithdrawVerificationsCommand command) {
        verifications.updateUnfinished(command.workItemId(), verification -> {
            // Nothing claims a withdrawn one again, so a holder that has died would leave its sandboxes.
            if (verification.status() == VerificationStatus.RUNNING) {
                cleanup.removeLater(CheckSandboxes.of(verification.id(), verification.attempts()));
            }
            verification.withdraw();
        });
        return DomainCommandResponse.successResponse(command.workItemId());
    }
}
