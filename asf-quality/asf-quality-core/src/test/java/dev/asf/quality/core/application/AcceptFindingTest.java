package dev.asf.quality.core.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.Severity;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.core.AcceptRejection;
import dev.asf.quality.core.ClaimedVerification;
import dev.asf.quality.core.Fakes;
import dev.asf.quality.core.SandboxCleanup;
import dev.asf.quality.core.Fingerprints;
import dev.asf.quality.core.VerificationHistory;
import dev.asf.quality.core.Verifier;
import dev.asf.quality.core.application.acceptfinding.AcceptFindingCommand;
import dev.asf.quality.core.application.acceptfinding.AcceptFindingCommandHandler;
import dev.asf.quality.core.application.claimverification.ClaimVerificationCommand;
import dev.asf.quality.core.application.claimverification.ClaimVerificationCommandHandler;
import dev.asf.quality.core.application.evaluateverification.EvaluateVerificationCommand;
import dev.asf.quality.core.application.evaluateverification.EvaluateVerificationCommandHandler;
import dev.asf.quality.core.application.requestverification.RequestVerificationCommand;
import dev.asf.quality.core.application.requestverification.RequestVerificationCommandHandler;
import dev.asf.quality.core.domain.model.CheckContext;
import dev.asf.quality.core.domain.model.CheckResult;
import dev.asf.quality.core.domain.model.Criteria;
import dev.asf.quality.core.domain.model.Finding;
import dev.asf.quality.core.domain.model.VerificationStatus;
import dev.asf.quality.core.domain.port.FactoryCheck;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A finding of a scan can be accepted by a user with the role {@code security} who did not request the work. */
class AcceptFindingTest {

    private static final WorkItemId WORK = new WorkItemId(new UUID(0, 1));
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);

    private final Fakes.Verifications verifications = new Fakes.Verifications();
    private final Fakes.Artifacts artifacts = new Fakes.Artifacts();
    private final Fakes.Accepted accepted = new Fakes.Accepted();
    /** The line that the scan is about; a later round may change it. */
    private String line = "password = hunter2";
    private int round;

    private final FactoryCheck secrets = new FactoryCheck() {
        @Override
        public Set<QualityCheck> covers() {
            return Set.of(QualityCheck.SECRETS);
        }

        @Override
        public CheckResult run(CheckContext context) {
            return new CheckResult(List.of(new Finding(
                    Severity.HIGH, "secrets", "generic-password", "A.java", 3, "A credential", "It leaks",
                    Fingerprints.of("secrets", "generic-password", "A.java", line))));
        }
    };

    @Test
    void anAcceptedFindingNoLongerHoldsTheChangeAndStaysVisible() {
        assertEquals(VerificationStatus.FAILED, verify());

        assertEquals(Optional.empty(), accept("guard", "It is an example value"));

        assertEquals(VerificationStatus.PASSED, verify());
        var finding = history().of(WORK).getLast().findings().getFirst();
        assertEquals("guard", finding.accepted().by());
        assertEquals("It is an example value", finding.accepted().reason());
    }

    @Test
    void theRequesterIsRejectedAlsoWithTheRole() {
        verify();

        assertEquals(Optional.of(AcceptRejection.REQUESTER), accept(Fakes.REQUESTER, "trust me"));

        assertEquals(VerificationStatus.FAILED, verify());
    }

    @Test
    void anotherUserWithoutTheRoleIsRejected() {
        verify();

        assertEquals(Optional.of(AcceptRejection.NOT_AN_APPROVER), accept("ops", "trust me"));
    }

    @Test
    void aReasonIsRequired() {
        verify();

        assertEquals(Optional.of(AcceptRejection.NO_REASON), accept("guard", " "));
        assertTrue(accepted.stored.isEmpty());
    }

    @Test
    void theAcceptanceDoesNotCountForAnotherValueInTheLine() {
        verify();
        accept("guard", "example");

        line = "password = correct-horse";

        assertEquals(VerificationStatus.FAILED, verify());
    }

    private Optional<AcceptRejection> accept(String actor, String reason) {
        var fingerprint = history().of(WORK).getLast().findings().getFirst().fingerprint();
        var response = new AcceptFindingCommandHandler(
                        accepted, history(), (user, workItem) -> workItem.equals(WORK) && Set.of("guard", Fakes.REQUESTER).contains(user),
                        Fakes.workItems(WORK), CLOCK)
                .handle(new AcceptFindingCommand(WORK, fingerprint, reason, actor));
        return response.isSuccess() ? Optional.empty() : Optional.of((AcceptRejection) response.getResponse());
    }

    private VerificationHistory history() {
        return new VerificationHistory(verifications, artifacts, accepted);
    }

    private VerificationStatus verify() {
        var id = new UUID(1, ++round);
        new RequestVerificationCommandHandler(verifications, CLOCK)
                .handle(new RequestVerificationCommand(
                        id, WORK, new RunId(new UUID(2, round)), "test",
                        new Criteria(Set.of(QualityCheck.SECRETS), Severity.HIGH, null)));
        var claimed = (ClaimedVerification) new ClaimVerificationCommandHandler(
                        verifications, new SandboxCleanup(null, null), Duration.ofSeconds(60), CLOCK)
                .handle(new ClaimVerificationCommand())
                .getResponse();
        var verifier = new Verifier(
                List.of(secrets), artifacts, Fakes.results(Optional.empty()), Fakes.workItems(WORK), accepted);
        new EvaluateVerificationCommandHandler(
                        verifications, verifier, artifacts, Duration.ofSeconds(30), Duration.ofMillis(1), CLOCK)
                .handle(new EvaluateVerificationCommand(claimed.id(), claimed.attempt()));
        return verifications.stored.get(id).status();
    }
}
