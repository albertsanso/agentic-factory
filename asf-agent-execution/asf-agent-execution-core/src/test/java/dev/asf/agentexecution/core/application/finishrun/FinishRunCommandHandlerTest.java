package dev.asf.agentexecution.core.application.finishrun;

import dev.asf.platform.kernel.Patch;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ChangePolicy;
import dev.asf.agentexecution.core.domain.model.FailureCause;
import dev.asf.knowledge.api.NewArtifact;
import dev.asf.agentexecution.core.FakeAgents;
import dev.asf.agentexecution.core.FakeArtifacts;
import dev.asf.agentexecution.core.FakeToolCalls;
import dev.asf.agentexecution.core.RunArtifacts;
import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.agentexecution.core.domain.model.RiskClaim;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunOutcome;
import dev.asf.agentexecution.core.domain.model.RunStatus;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How a run ends when it used a sandbox. The rest is covered by the tests of the control plane. */
class FinishRunCommandHandlerTest {

    private static final RunId RUN = new RunId(new UUID(0, 1));
    private static final RunOutcome SUCCESS = new RunOutcome.Succeeded("s", "o");
    private static final RunOutcome DEFECTS = new RunOutcome.DefectsFound("s", "findings");

    private final FakeRepository repository = new FakeRepository();
    private final FakeSandboxes sandboxes = new FakeSandboxes();
    private final FakeToolCalls toolCalls = new FakeToolCalls();
    private final FakeArtifacts artifacts = new FakeArtifacts();
    private final dev.asf.agentexecution.core.FakeEgressRequests egressRequests =
            new dev.asf.agentexecution.core.FakeEgressRequests();
    private final FakeAgents agents = new FakeAgents();
    private final FinishRunCommandHandler handler = new FinishRunCommandHandler(
            repository,
            toolCalls,
            sandboxes,
            new SandboxCleaner(sandboxes, dev.asf.agentexecution.core.domain.port.SandboxRemovalRepository.NONE, egressRequests),
            agents,
            new RunArtifacts(artifacts));

    @Test
    void storesTheRequestsOfTheProxyBeforeCollectingTheChangesAndSurvivesAFailedRead() {
        sandboxes.changes = Optional.of(new ChangeSet("abc", Patch.of("diff".getBytes())));
        sandboxes.egress = java.util.List.of(new dev.asf.execution.api.EgressRequest(
                1, java.time.Instant.EPOCH, "other.test", 443, "REFUSED", "NOT_LISTED"));

        handler.handle(new FinishRunCommand(RUN, 1, SUCCESS));

        assertEquals(1, egressRequests.stored.size());
        assertEquals("other.test", egressRequests.stored.getFirst().host());
        assertNull(egressRequests.stored.getFirst().toolCallId());
    }

    @Test
    void aFailedReadOfTheProxyDoesNotBlockTheFinish() {
        sandboxes.changes = Optional.of(new ChangeSet("abc", Patch.of("diff".getBytes())));
        sandboxes.egressFails = true;

        handler.handle(new FinishRunCommand(RUN, 1, SUCCESS));

        assertEquals(SUCCESS, repository.run.result());
        assertTrue(sandboxes.destroyed);
    }

    /** The content of the change set that was stored, or null if none was. */
    private String storedPatch() {
        return artifacts.stored.values().stream()
                .filter(a -> a.type().equals("change-set"))
                .map(a -> new String(a.content()))
                .findFirst()
                .orElse(null);
    }

    @Test
    void storesTheChangesAndDestroysTheSandbox() {
        sandboxes.changes = Optional.of(new ChangeSet("abc", Patch.of("diff".getBytes())));

        handler.handle(new FinishRunCommand(RUN, 1, SUCCESS));

        assertEquals(SUCCESS, repository.run.result());
        assertEquals("diff", storedPatch());
        assertTrue(sandboxes.destroyed);
        assertEquals(List.of(RUN.value() + "/1"), toolCalls.deleted);
    }

    @Test
    void storesTheReportAndTheChangeSetAsArtifactsOfTheRun() {
        sandboxes.changes = Optional.of(new ChangeSet("abc", Patch.of("diff".getBytes())));

        handler.handle(new FinishRunCommand(RUN, 1, SUCCESS));

        var types = artifacts.stored.values().stream().map(a -> a.type() + "@" + a.schemaVersion()).toList();
        assertEquals(List.of("report@1.0.0", "change-set@2.0.0"), types);
        var report = artifacts.stored.values().iterator().next();
        assertEquals("implement", report.stage());
        assertEquals(RUN, report.runId());
        assertEquals(1, report.attempt());
        assertEquals("{\"output\":\"o\",\"defectsFound\":false}", new String(report.content()));
        assertEquals("coder", report.attributes().get("agentRole"));
    }

    @Test
    void storesTheReportOfARunThatFoundDefectsAsDefects() {
        sandboxes.changes = Optional.of(new ChangeSet("abc", Patch.of("diff".getBytes())));

        handler.handle(new FinishRunCommand(RUN, 1, DEFECTS));

        var report = artifacts.stored.values().iterator().next();
        assertEquals("{\"output\":\"findings\",\"defectsFound\":true}", new String(report.content()));
        assertEquals("true", report.attributes().get("defectsFound"));
    }

    @Test
    void takesTheReportOfTheWorkerWhenItSentOne() {
        sandboxes.changes = Optional.of(new ChangeSet("abc", Patch.of("diff".getBytes())));
        var report = "{\"output\":\"mine\",\"defectsFound\":false}";

        handler.handle(new FinishRunCommand(RUN, 1, new RunOutcome.Succeeded("s", "o", null, report)));

        assertEquals(report, new String(artifacts.stored.values().iterator().next().content()));
    }

    @Test
    void storesTheArtifactsOnceWhenTheWorkerReportsAgain() {
        sandboxes.changes = Optional.of(new ChangeSet("abc", Patch.of("diff".getBytes())));

        handler.handle(new FinishRunCommand(RUN, 1, SUCCESS));
        repository.reopen();
        handler.handle(new FinishRunCommand(RUN, 1, SUCCESS));

        assertEquals(2, artifacts.stored.size());
    }

    @Test
    void failsARunWhoseReportBreaksItsSchemaAndKeepsItsChangesOutOfTheStore() {
        sandboxes.changes = Optional.of(new ChangeSet("abc", Patch.of("diff".getBytes())));
        artifacts.rejections.put("report", "The artifact of type report@1.0.0 breaks its schema: output is missing");

        handler.handle(new FinishRunCommand(RUN, 1, SUCCESS));

        assertEquals(
                new RunOutcome.Failed(
                        "The artifact of type report@1.0.0 breaks its schema: output is missing", FailureCause.AGENT),
                repository.run.result());
        assertEquals(RunStatus.FAILED, repository.run.status());
        assertNull(storedPatch());
        assertTrue(artifacts.stored.isEmpty());
        assertTrue(sandboxes.destroyed);
    }

    @Test
    void failsARunWithoutASandboxWhoseReportBreaksItsSchema() {
        repository.run = Run.createExisting(
                RUN, repository.run.task(), new AgentVersionNumber(1, 0, 0), RunStatus.RUNNING, 1, Instant.MAX, "hash",
                false, null);
        artifacts.rejections.put("report", "broken");

        handler.handle(new FinishRunCommand(RUN, 1, SUCCESS));

        assertEquals(new RunOutcome.Failed("broken", FailureCause.AGENT), repository.run.result());
        assertTrue(artifacts.stored.isEmpty());
    }

    private static final String SPECIFICATION = """
            {"summary":"Totals are rounded","criteria":[{"id":"AC-1","text":"Halves round up"},
             {"id":"AC-2","text":"Negative totals round too"}],"assumptions":[],"outOfScope":[],"designNotes":""}""";

    private void specifying() {
        agents.produces = new dev.asf.agentexecution.core.domain.model.ProducedType("specification", "1.0.0");
        agents.changes = dev.asf.agentexecution.core.domain.model.ChangePolicy.DISCARD;
    }

    @Test
    void storesASpecificationOnceWhenTheWorkerReportsAgain() {
        specifying();
        var outcome = new RunOutcome.Succeeded("s", SPECIFICATION, null, SPECIFICATION);

        handler.handle(new FinishRunCommand(RUN, 1, outcome));
        repository.reopen();
        handler.handle(new FinishRunCommand(RUN, 1, outcome));

        assertEquals(outcome, repository.run.result());
        var stored = artifacts.stored.values().stream().map(a -> a.type() + "@" + a.schemaVersion()).toList();
        assertEquals(List.of("specification@1.0.0"), stored);
    }

    @Test
    void failsARunWhoseSpecificationNobodyCouldApproveAndStoresNothing() {
        specifying();
        var wrong = java.util.Map.of(
                SPECIFICATION.replaceAll("(?s)\"criteria\":\\[.*?\\]", "\"criteria\":[]"),
                "The specification has no acceptance criterion",
                SPECIFICATION.replace("Totals are rounded", " "),
                "The specification has no summary",
                SPECIFICATION.replace("Halves round up", "  "),
                "The criterion AC-1 of the specification has no text",
                SPECIFICATION.replace("\"AC-1\"", "\"\""),
                "The specification has a criterion without an ID",
                SPECIFICATION.replace("AC-2", "AC-1 "),
                "The specification has two criteria with the ID AC-1");
        wrong.forEach((report, problem) -> {
            repository.reopen();

            handler.handle(new FinishRunCommand(RUN, 1, new RunOutcome.Succeeded("s", report, null, report)));

            assertEquals(new RunOutcome.Failed(problem, FailureCause.AGENT), repository.run.result());
            assertTrue(artifacts.stored.isEmpty());
        });
    }

    @Test
    void failsARunThatFindsDefectsWhereASpecificationIsAsked() {
        specifying();

        handler.handle(new FinishRunCommand(
                RUN, 1, new RunOutcome.DefectsFound("s", SPECIFICATION, null, SPECIFICATION)));

        assertEquals(
                new RunOutcome.Failed("An agent that writes a specification cannot report defects", FailureCause.AGENT),
                repository.run.result());
        assertTrue(artifacts.stored.isEmpty());
    }

    @Test
    void keepsWhoseFailureTheWorkerReported() {
        for (var cause : FailureCause.values()) {
            repository.reopen();

            handler.handle(new FinishRunCommand(RUN, 1, new RunOutcome.Failed("why", cause)));

            assertEquals(new RunOutcome.Failed("why", cause), repository.run.result());
        }
    }

    @Test
    void storesNothingForAFailedRun() {
        handler.handle(new FinishRunCommand(RUN, 1, new RunOutcome.Failed("blocked")));

        assertTrue(artifacts.attempts.isEmpty());
    }

    @Test
    void keepsTheRunOpenWhenTheSandboxIsLost() {
        sandboxes.changes = Optional.empty();

        assertThrows(SandboxException.class, () -> handler.handle(new FinishRunCommand(RUN, 1, SUCCESS)));

        assertNull(repository.run.result());
    }

    @Test
    void failsTheRunWhenTheChangesCannotBeUsed() {
        sandboxes.failure = new SandboxException(Reason.REJECTED, "too large");

        handler.handle(new FinishRunCommand(RUN, 1, SUCCESS));

        assertEquals(new RunOutcome.Failed("too large", FailureCause.AGENT), repository.run.result());
        assertNull(storedPatch());
    }

    @Test
    void storesTheChangesOfARunThatFoundDefects() {
        sandboxes.changes = Optional.of(new ChangeSet("abc", Patch.of("diff".getBytes())));

        handler.handle(new FinishRunCommand(RUN, 1, DEFECTS));

        assertEquals(DEFECTS, repository.run.result());
        assertEquals("diff", storedPatch());
        assertTrue(sandboxes.destroyed);
    }

    @Test
    void keepsTheRunThatFoundDefectsOpenWhenTheSandboxIsLost() {
        sandboxes.changes = Optional.empty();

        assertThrows(SandboxException.class, () -> handler.handle(new FinishRunCommand(RUN, 1, DEFECTS)));

        assertNull(repository.run.result());
    }

    @Test
    void failsTheRunThatFoundDefectsWhenTheChangesCannotBeUsed() {
        sandboxes.failure = new SandboxException(Reason.REJECTED, "too large");

        handler.handle(new FinishRunCommand(RUN, 1, DEFECTS));

        assertEquals(new RunOutcome.Failed("too large", FailureCause.AGENT), repository.run.result());
        assertNull(storedPatch());
    }

    @Test
    void keepsOnlyTheReportOfAVersionThatDiscardsItsChanges() {
        agents.changes = ChangePolicy.DISCARD;
        for (var outcome : List.of(SUCCESS, DEFECTS)) {
            repository.reopen();
            artifacts.stored.clear();
            sandboxes.destroyed = false;
            artifacts.store(new NewArtifact(
                    new UUID(0, 9), new WorkItemId(new UUID(0, 2)), "test", "change-set", "2.0.0", null, 0,
                    java.util.Map.of(), "earlier".getBytes()));
            // Asking a sandbox that cannot answer would fail the run.
            sandboxes.failure = new SandboxException(Reason.REJECTED, "asked for changes");

            handler.handle(new FinishRunCommand(RUN, 1, outcome));

            assertEquals(outcome, repository.run.result());
            assertEquals(
                    List.of("change-set", "report"),
                    artifacts.stored.values().stream().map(NewArtifact::type).toList());
            assertEquals("earlier", storedPatch());
            assertTrue(sandboxes.destroyed);
        }
    }

    @Test
    void theDefectsOfAReportWithFindingsNameThem() {
        sandboxes.changes = Optional.of(new ChangeSet("abc", Patch.of("diff".getBytes())));
        var report = "{\"output\":\"Reviewed.\",\"defectsFound\":true,\"findings\":[{\"severity\":\"high\","
                + "\"category\":\"security\",\"path\":\"A.java\",\"line\":3,\"problem\":\"leak\","
                + "\"consequence\":\"data is lost\"}]}";

        handler.handle(new FinishRunCommand(RUN, 1, new RunOutcome.DefectsFound("s", "Reviewed.", null, report)));

        var findings = ((RunOutcome.DefectsFound) repository.run.result()).findings();
        assertTrue(findings.contains("high security `A.java:3`: leak"), findings);
        assertTrue(findings.contains("data is lost"), findings);
    }

    @Test
    void ignoresAReportFromAnEarlierAttempt() {
        var later = Instant.now().plusSeconds(60);
        repository.run = Run.createExisting(
                RUN, repository.run.task(), new AgentVersionNumber(1, 0, 0), RunStatus.RUNNING, 2, later, "hash", true, null);

        handler.handle(new FinishRunCommand(RUN, 1, SUCCESS));

        assertNull(repository.run.result());
        assertFalse(sandboxes.destroyed);
        assertEquals(List.of(), toolCalls.deleted);
    }

    private static class FakeSandboxes implements SandboxApi {

        Optional<ChangeSet> changes = Optional.empty();
        SandboxException failure;
        boolean destroyed;
        java.util.List<dev.asf.execution.api.EgressRequest> egress = java.util.List.of();
        boolean egressFails;

        @Override
        public void create(SandboxSpec spec) {}

        @Override
        public CommandResult run(SandboxId id, Command command) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ChangeSet> changes(SandboxId id) {
            if (failure != null) {
                throw failure;
            }
            return changes;
        }

        @Override
        public List<String> repositories() {
            throw new UnsupportedOperationException();
        }

        @Override
        public java.util.List<dev.asf.execution.api.EgressRequest> egress(SandboxId id) {
            if (egressFails) {
                throw new SandboxException(Reason.UNAVAILABLE, "not reachable");
            }
            return egress;
        }

        @Override
        public void destroy(SandboxId id) {
            destroyed = true;
        }
    }

    private static class FakeRepository implements RunRepository {

        Run run = Run.createExisting(
                RUN,
                new RunTask(new WorkItemId(new UUID(0, 2)), "implement", "coder", "demo", "Do it"),
                new AgentVersionNumber(1, 0, 0),
                RunStatus.RUNNING,
                1,
                Instant.MAX,
                "hash",
                true,
                null);

        /** Opens the run again, as if the end of the first report was lost on its way to the worker. */
        void reopen() {
            run = Run.createExisting(
                    RUN, run.task(), run.agentVersion(), RunStatus.RUNNING, 1, Instant.MAX, "hash", true, null);
        }

        @Override
        public Optional<Run> find(RunId id) {
            return Optional.of(run);
        }

        @Override
        public boolean update(RunId id, Predicate<Run> change) {
            return change.test(run);
        }

        @Override
        public void insertIfAbsent(Run run) {}

        @Override
        public void updateUnfinished(WorkItemId workItemId, Consumer<Run> change) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Run> findByTokenHash(String tokenHash) {
            return Optional.empty();
        }

        @Override
        public Optional<Run> updateNextClaimable(Instant now, int maxAttempts, Consumer<Run> change) {
            return Optional.empty();
        }

        @Override
        public void updateExhausted(Instant now, int maxAttempts, Consumer<Run> change) {}

        @Override
        public Optional<RiskClaim> highestRiskClaim(WorkItemId workItemId) {
            throw new UnsupportedOperationException();
        }
    }
}
