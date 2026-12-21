package dev.asf.quality.core.application.evaluateverification;

import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.knowledge.api.NewArtifact;
import dev.asf.quality.core.CheckBrokenException;
import dev.asf.quality.core.CheckReport;
import dev.asf.quality.core.CheckReports;
import dev.asf.quality.core.CheckUnavailableException;
import dev.asf.quality.core.Verifier;
import dev.asf.quality.core.domain.model.Verification;
import dev.asf.quality.core.domain.model.VerificationStatus;
import dev.asf.quality.core.domain.port.VerificationRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The checks run outside any transaction; the result, its artifact and the event are stored in one. A check that
 * could not run is neither passed nor failed: it is tried again, and after the last attempt the result is broken.
 */
public class EvaluateVerificationCommandHandler extends DomainCommandHandler<EvaluateVerificationCommand> {

    private static final Logger log = LoggerFactory.getLogger(EvaluateVerificationCommandHandler.class);

    private final VerificationRepository verifications;
    private final Verifier verifier;
    private final ArtifactStore artifacts;
    private final Duration retryDelay;
    private final Clock clock;

    public EvaluateVerificationCommandHandler(
            VerificationRepository verifications,
            Verifier verifier,
            ArtifactStore artifacts,
            Duration retryDelay,
            Clock clock) {
        this.verifications = verifications;
        this.verifier = verifier;
        this.artifacts = artifacts;
        this.retryDelay = retryDelay;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(EvaluateVerificationCommand command) {
        var held = verifications.find(command.verificationId()).filter(v -> v.isHeldBy(command.attempt()));
        if (held.isEmpty()) {
            return DomainCommandResponse.successResponse(command.verificationId());
        }
        var verification = held.get();
        try {
            var report = verifier.verify(verification);
            record(verification, command.attempt(), report);
        } catch (CheckBrokenException e) {
            broken(verification, command.attempt(), e.getMessage());
        } catch (CheckUnavailableException e) {
            retry(verification, command.attempt(), e.getMessage(), e);
        } catch (RuntimeException e) {
            // Unforeseen: taken for temporary, and broken after the last attempt.
            retry(verification, command.attempt(), "The checks could not run: " + e.getMessage(), e);
        }
        return DomainCommandResponse.successResponse(command.verificationId());
    }

    private void record(Verification verification, int attempt, CheckReport report) {
        var artifactId = UUID.nameUUIDFromBytes(
                (verification.id() + "/" + CheckReports.TYPE).getBytes(StandardCharsets.UTF_8));
        var result = report.defectsFound() ? VerificationStatus.FAILED : VerificationStatus.PASSED;
        var text = report.findings().isEmpty()
                ? report.output()
                : report.output() + "\n\n## Findings\n" + CheckReports.list(report.findings());
        verifications.update(verification.id(), current -> {
            // Withdrawn or claimed again in the meantime: nothing is stored or told.
            if (!current.finish(attempt, result, artifactId, text, clock.instant())) {
                return;
            }
            artifacts.store(new NewArtifact(
                    artifactId,
                    current.workItemId(),
                    current.stage(),
                    CheckReports.TYPE,
                    CheckReports.VERSION,
                    current.runId(),
                    0,
                    Map.of("agentRole", CheckReports.ROLE, "defectsFound", Boolean.toString(report.defectsFound())),
                    CheckReports.write(report)));
        });
    }

    private void broken(Verification verification, int attempt, String reason) {
        verifications.update(
                verification.id(),
                current -> current.finish(attempt, VerificationStatus.BROKEN, null, reason, clock.instant()));
    }

    private void retry(Verification verification, int attempt, String reason, RuntimeException cause) {
        log.warn("Verification {} of work item {}: attempt {} failed: {}",
                verification.id(), verification.workItemId().value(), attempt, reason, cause);
        verifications.update(verification.id(), current -> {
            if (!current.isHeldBy(attempt)) {
                return;
            }
            if (current.exhausted()) {
                current.finish(attempt, VerificationStatus.BROKEN, null, reason, clock.instant());
            } else {
                current.release(attempt, clock.instant().plus(retryDelay));
            }
        });
    }
}
