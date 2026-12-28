package dev.asf.quality.core.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxId;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.Severity;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.core.CheckBrokenException;
import dev.asf.quality.core.domain.model.Acceptance;
import dev.asf.quality.core.domain.model.AcceptedFinding;
import dev.asf.quality.core.domain.model.CheckContext;
import dev.asf.quality.core.CheckReports;
import dev.asf.quality.core.CheckSandboxes;
import dev.asf.quality.core.SandboxCleanup;
import dev.asf.quality.core.domain.port.SandboxRemovals;
import dev.asf.quality.core.domain.model.CheckResult;
import dev.asf.quality.core.CheckUnavailableException;
import dev.asf.quality.core.ClaimedVerification;
import dev.asf.quality.core.domain.port.FactoryCheck;
import dev.asf.quality.core.Fakes;
import dev.asf.quality.core.Verifier;
import dev.asf.quality.core.application.claimverification.ClaimVerificationCommand;
import dev.asf.quality.core.application.claimverification.ClaimVerificationCommandHandler;
import dev.asf.quality.core.application.evaluateverification.EvaluateVerificationCommand;
import dev.asf.quality.core.application.evaluateverification.EvaluateVerificationCommandHandler;
import dev.asf.quality.core.application.requestverification.RequestVerificationCommand;
import dev.asf.quality.core.application.requestverification.RequestVerificationCommandHandler;
import dev.asf.quality.core.application.withdrawverifications.WithdrawVerificationsCommand;
import dev.asf.quality.core.application.withdrawverifications.WithdrawVerificationsCommandHandler;
import dev.asf.quality.core.domain.model.Criteria;
import dev.asf.quality.core.domain.model.Criterion;
import dev.asf.quality.core.domain.model.Finding;
import dev.asf.quality.core.domain.model.VerificationStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class VerificationTest {

    private static final WorkItemId WORK = new WorkItemId(new UUID(0, 1));
    private static final RunId RUN = new RunId(new UUID(0, 2));
    private static final UUID ID = new UUID(0, 3);

    private final Fakes.Verifications verifications = new Fakes.Verifications();
    private final Fakes.Artifacts artifacts = new Fakes.Artifacts();
    private final Fakes.Accepted accepted = new Fakes.Accepted();
    private Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final Clock clock = new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    };
    private final List<FactoryCheck> checks = new ArrayList<>();
    private final Removals removals = new Removals();
    private final SandboxCleanup cleanup = new SandboxCleanup(null, removals);

    @Test
    void aRepeatedRequestCreatesOne() {
        request(Set.of());
        request(Set.of());

        assertEquals(1, verifications.stored.size());
    }

    @Test
    void passesWithoutFindingsAndTellsItOnce() {
        report("done", "");
        request(Set.of());

        evaluate();

        assertEquals(VerificationStatus.PASSED, status());
        assertEquals(1, verifications.published.size());
        var report = CheckReports.read(artifacts.find(verifications.stored.get(ID).artifactId())
                .orElseThrow()
                .content());
        assertTrue(!report.defectsFound(), report.output());
    }

    @Test
    void anAgentThatSaysItIsDoneDoesNotPassASevereFinding() {
        report("done", finding("high"));
        request(Set.of());

        evaluate();

        assertEquals(VerificationStatus.FAILED, status());
        var event = verifications.published.getFirst();
        assertTrue(event.text().contains("SQL from input"), event.text());
    }

    @Test
    void aFindingBelowTheSeverityDoesNotHoldTheStage() {
        report("done", finding("medium"));
        request(Set.of());

        evaluate();

        assertEquals(VerificationStatus.PASSED, status());
    }

    @Test
    void aCheckThatIsNotThereIsBrokenNotPassed() {
        request(Set.of(QualityCheck.SECRETS));

        evaluate();

        assertEquals(VerificationStatus.BROKEN, status());
        assertTrue(verifications.published.getFirst().text().contains("secrets"));
        assertTrue(artifacts.stored.isEmpty());
    }

    @Test
    void aCheckThatCannotBeReadIsBrokenAtOnce() {
        checks.add(check(_ -> {
            throw new CheckBrokenException("The check 'secrets' failed: gitleaks ended with an error");
        }));
        request(Set.of(QualityCheck.SECRETS));

        evaluate();

        assertEquals(VerificationStatus.BROKEN, status());
        assertTrue(verifications.stored.get(ID).reason().contains("gitleaks"));
    }

    @Test
    void anUnavailableCheckIsTriedThreeTimesAndThenBroken() {
        checks.add(check(_ -> {
            throw new CheckUnavailableException("The check 'secrets' has no sandbox", null);
        }));
        request(Set.of(QualityCheck.SECRETS));

        for (int attempt = 1; attempt < 3; attempt++) {
            evaluate();
            assertEquals(VerificationStatus.PENDING, status());
            assertNull(claim());
            now = now.plusSeconds(31);
        }
        evaluate();

        assertEquals(VerificationStatus.BROKEN, status());
        assertEquals(1, verifications.published.size());
    }

    @Test
    void anOutageOfExecutionUsesUpNoAttempt() {
        var calls = new int[1];
        checks.add(check(_ -> {
            if (++calls[0] <= 5) {
                now = now.plusSeconds(10);
                throw unreachable();
            }
            return List.of();
        }));
        request(Set.of(QualityCheck.SECRETS));

        evaluate();

        assertEquals(VerificationStatus.PASSED, status());
        assertEquals(1, verifications.stored.get(ID).attempts());
    }

    @Test
    void anOutageThatLastsLongerUsesUpTheAttempt() {
        checks.add(check(_ -> {
            now = now.plus(Duration.ofMinutes(2));
            throw unreachable();
        }));
        request(Set.of(QualityCheck.SECRETS));

        evaluate();

        assertEquals(VerificationStatus.PENDING, status());
        assertEquals(1, verifications.stored.get(ID).attempts());
    }

    @Test
    void theSandboxesOfALostAttemptAreNotedAlsoAfterTheLastOne() {
        request(Set.of());

        claim();
        assertEquals(List.of(), removals.noted);
        for (int attempt = 1; attempt <= 3; attempt++) {
            now = now.plus(Duration.ofMinutes(2));
            claim();
            assertTrue(removals.noted.containsAll(CheckSandboxes.of(ID, attempt)), "attempt " + attempt);
        }

        assertEquals(VerificationStatus.BROKEN, status());
    }

    @Test
    void anExpiredLeaseIsClaimedAgainAndTheLastOneEndsBroken() {
        request(Set.of());

        for (int attempt = 1; attempt <= 3; attempt++) {
            assertEquals(new ClaimedVerification(ID, attempt), claim());
            now = now.plus(Duration.ofMinutes(2));
        }

        assertNull(claim());
        assertEquals(VerificationStatus.BROKEN, status());
    }

    @Test
    void aWithdrawnOnePublishesNothingAlsoWhenItsResultArrives() {
        request(Set.of());
        var claimed = claim();

        new WithdrawVerificationsCommandHandler(verifications, cleanup)
                .handle(new WithdrawVerificationsCommand(WORK));
        evaluate(claimed);

        assertEquals(CheckSandboxes.of(ID, 1), removals.noted);

        assertEquals(VerificationStatus.WITHDRAWN, status());
        assertTrue(verifications.published.isEmpty());
        assertTrue(artifacts.stored.isEmpty());
    }

    @Test
    void theChecksThatAreNoFindingsHaveNoLineAboutFindings() {
        assertEquals("test-only", QualityCheck.TEST_ONLY.label());
        assertEquals("coverage-gain", QualityCheck.COVERAGE_GAIN.label());
        assertEquals(Optional.of(QualityCheck.TEST_ONLY), QualityCheck.of("test-only"));
        assertEquals(
                List.of("secrets", "code", "dependencies", "tests"),
                List.of(QualityCheck.SECRETS, QualityCheck.CODE, QualityCheck.DEPENDENCIES, QualityCheck.TESTS).stream()
                        .map(QualityCheck::label)
                        .toList());
        report("done", "");
        checks.add(new FactoryCheck() {
            @Override
            public Set<QualityCheck> covers() {
                return Set.of(QualityCheck.TEST_ONLY);
            }

            @Override
            public CheckResult run(CheckContext context) {
                return new CheckResult(List.of());
            }
        });
        request(Set.of(QualityCheck.TEST_ONLY));

        evaluate();

        var output = CheckReports.read(artifacts.find(verifications.stored.get(ID).artifactId())
                        .orElseThrow()
                        .content())
                .output();
        assertTrue(!output.contains("test-only"), output);
    }

    @Test
    void showsTheOutputOfTheEndToEndTestsOnlyAfterACleanScanInAnyOrder() {
        for (var scanFirst : List.of(true, false)) {
            var shown = endToEndReport(Set.of(QualityCheck.SECRETS, QualityCheck.END_TO_END), scanFirst, List.of(), false);
            assertTrue(shown.contains("output of a machine") && shown.contains("password=hunter2"), shown);

            for (var accepted : List.of(false, true)) {
                var hidden = endToEndReport(
                        Set.of(QualityCheck.SECRETS, QualityCheck.END_TO_END), scanFirst, List.of(secret()), accepted);
                assertTrue(!hidden.contains("hunter2") && hidden.contains("holds a credential"), hidden);
            }

            var unscanned = endToEndReport(Set.of(QualityCheck.END_TO_END), scanFirst, List.of(), false);
            assertTrue(!unscanned.contains("hunter2") && unscanned.contains("does not scan"), unscanned);
        }
    }

    @Test
    void theCriterionOfTheEndToEndTestsAppearsOnce() {
        var output = endToEndReport(Set.of(QualityCheck.END_TO_END), true, List.of(), false);

        assertEquals(1, output.split("\n- end-to-end:", -1).length - 1, output);
        assertEquals(VerificationStatus.FAILED, status());
    }

    private static Finding secret() {
        return new Finding(Severity.HIGH, "secrets", "key", "A.java", 1, "A credential", "Usable", "fingerprint");
    }

    private String endToEndReport(
            Set<QualityCheck> requested, boolean scanFirst, List<Finding> secrets, boolean accept) {
        verifications.stored.clear();
        artifacts.stored.clear();
        checks.clear();
        accepted.stored.clear();
        report("done", "");
        FactoryCheck endToEnd = new FactoryCheck() {
            @Override
            public Set<QualityCheck> covers() {
                return Set.of(QualityCheck.END_TO_END);
            }

            @Override
            public CheckResult run(CheckContext context) {
                return new CheckResult(
                        List.of(),
                        List.of(new Criterion("end-to-end", "the end-to-end tests pass", "tests failed", false)),
                        null,
                        List.of(),
                        new CheckResult.MachineOutput("step 'tests'", "password=hunter2"));
            }
        };
        var scan = check(_ -> secrets);
        checks.addAll(scanFirst ? List.of(scan, endToEnd) : List.of(endToEnd, scan));
        if (accept) {
            accepted.insertIfAbsent(AcceptedFinding.accept(WORK, "fingerprint", new Acceptance("ann", "test data", now)));
        }
        request(requested);
        evaluate();
        return CheckReports.read(artifacts.find(verifications.stored.get(ID).artifactId())
                        .orElseThrow()
                        .content())
                .output();
    }

    @Test
    void aGainThatNothingMeasuresCannotPass() {
        request(Set.of(QualityCheck.COVERAGE_GAIN));

        evaluate();

        assertEquals(VerificationStatus.BROKEN, status());
        assertTrue(verifications.published.getFirst().text().contains("coverage-gain"));
    }

    private void request(Set<QualityCheck> requested) {
        new RequestVerificationCommandHandler(verifications, clock)
                .handle(new RequestVerificationCommand(
                        ID, WORK, RUN, "review", new Criteria(requested, Severity.HIGH, null)));
    }

    private ClaimedVerification claim() {
        return (ClaimedVerification) new ClaimVerificationCommandHandler(verifications, cleanup, Duration.ofSeconds(60), clock)
                .handle(new ClaimVerificationCommand())
                .getResponse();
    }

    private void evaluate() {
        evaluate(claim());
    }

    private void evaluate(ClaimedVerification claimed) {
        var verifier = new Verifier(
                checks, artifacts, Fakes.results(Optional.empty()), Fakes.workItems(WORK), accepted);
        new EvaluateVerificationCommandHandler(
                        verifications, verifier, artifacts, Duration.ofSeconds(30), Duration.ofMillis(1), clock)
                .handle(new EvaluateVerificationCommand(claimed.id(), claimed.attempt()));
    }

    private static class Removals implements SandboxRemovals {
        final List<SandboxId> noted = new ArrayList<>();

        @Override
        public void record(SandboxId id) {
            noted.add(id);
        }

        @Override
        public List<SandboxId> takeDue() {
            return List.of();
        }

        @Override
        public void removed(SandboxId id) {
            noted.remove(id);
        }
    }

    private static CheckUnavailableException unreachable() {
        return new CheckUnavailableException(
                "The check 'secrets' has no sandbox",
                new SandboxException(SandboxException.Reason.UNAVAILABLE, "Execution service not reachable"));
    }

    private VerificationStatus status() {
        return verifications.stored.get(ID).status();
    }

    private void report(String outcome, String findings) {
        artifacts.report(WORK, "review", RUN,
                "{\"output\":\"%s\",\"defectsFound\":false,\"findings\":[%s]}".formatted(outcome, findings));
    }

    private static String finding(String severity) {
        return "{\"severity\":\"%s\",\"category\":\"security\",\"path\":\"A.java\",\"line\":3,"
                .formatted(severity)
                + "\"problem\":\"SQL from input\",\"consequence\":\"data is read\"}";
    }

    private static FactoryCheck check(Function<CheckContext, List<Finding>> findings) {
        return new FactoryCheck() {
            @Override
            public Set<QualityCheck> covers() {
                return Set.of(QualityCheck.SECRETS);
            }

            @Override
            public CheckResult run(CheckContext context) {
                return new CheckResult(findings.apply(context));
            }
        };
    }
}
