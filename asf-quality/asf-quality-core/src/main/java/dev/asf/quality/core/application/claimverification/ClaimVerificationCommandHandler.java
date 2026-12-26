package dev.asf.quality.core.application.claimverification;

import dev.asf.quality.core.CheckSandboxes;
import dev.asf.quality.core.ClaimedVerification;
import dev.asf.quality.core.SandboxCleanup;
import dev.asf.quality.core.domain.model.VerificationStatus;
import dev.asf.quality.core.domain.port.VerificationRepository;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * A verification whose last allowed attempt lost its lease ends as broken instead of being claimed. Either way the
 * sandboxes of a lost attempt are noted for removal: whoever held it may have died before removing them.
 */
public class ClaimVerificationCommandHandler extends DomainCommandHandler<ClaimVerificationCommand> {

    private final VerificationRepository verifications;
    private final SandboxCleanup cleanup;
    private final Duration lease;
    private final Clock clock;

    public ClaimVerificationCommandHandler(
            VerificationRepository verifications, SandboxCleanup cleanup, Duration lease, Clock clock) {
        this.verifications = verifications;
        this.cleanup = cleanup;
        this.lease = lease;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ClaimVerificationCommand command) {
        var now = clock.instant();
        var claimed = verifications
                .updateNextClaimable(now, verification -> {
                    if (verification.status() == VerificationStatus.RUNNING) {
                        cleanup.removeLater(CheckSandboxes.of(verification.id(), verification.attempts()));
                    }
                    if (verification.exhausted()) {
                        verification.abandon(
                                "The checks did not finish after %d attempts".formatted(verification.attempts()), now);
                    } else {
                        verification.claim(now, now.plus(lease));
                    }
                })
                .filter(verification -> verification.status() == VerificationStatus.RUNNING)
                .map(verification -> new ClaimedVerification(verification.id(), verification.attempts()));
        return DomainCommandResponse.successResponse(claimed.orElse(null));
    }
}
