package dev.asf.agentexecution.core.application.finishrun;

import dev.asf.platform.kernel.Patch;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ChangePolicy;
import dev.asf.agentexecution.core.domain.model.FailureCause;
import dev.asf.knowledge.api.NewArtifact;
import dev.asf.agentexecution.core.FakeAgents;
import dev.asf.agentexecution.core.FakeArtifacts;
import dev.asf.agentexecution.core.FakeMerges;
import dev.asf.agentexecution.core.FakeToolCalls;
import dev.asf.agentexecution.core.Specifications;
import dev.asf.agentexecution.core.domain.model.RunStart;
import dev.asf.agentexecution.core.domain.model.TaskMerge;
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
    private final FakeMerges merges = new FakeMerges();
    private final FinishRunCommandHandler handler = new FinishRunCommandHandler(
            repository,
            toolCalls,
            sandboxes,
            new SandboxCleaner(sandboxes, dev.asf.agentexecution.core.domain.port.SandboxRemovalRepository.NONE, egressRequests),
            agents,
            new RunArtifacts(artifacts),
            new Specifications(artifacts, agents, workItems()),
            merges,
            workItems(),
            iterations());

    /** What the agent of a proposal was given. */
    private List<dev.asf.workmanagement.api.IterationApi.Candidate> candidates = List.of();

    private dev.asf.workmanagement.api.IterationApi iterations() {
        return new dev.asf.workmanagement.api.IterationApi() {
            @Override
            public Optional<RunningIteration> running(String project) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Candidate> candidates(WorkItemId proposalId) {
                return candidates;
            }
        };
    }

    /** What the work item implements of a requirement, or null. */
    private dev.asf.workmanagement.api.WorkItemView.Requirement requirement;

    /** The brief of the campaign of the work item, or null. */
    private dev.asf.workmanagement.api.BriefView brief;

    /** Only {@code find} is asked, for its requirement, and {@code brief}. */
    private dev.asf.workmanagement.api.WorkItemApi workItems() {
        return (dev.asf.workmanagement.api.WorkItemApi) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {dev.asf.workmanagement.api.WorkItemApi.class},
                (_, method, arguments) -> method.getName().equals("brief")
                        ? Optional.ofNullable(brief)
                        : requirement == null
                        ? Optional.empty()
                        : Optional.of(new dev.asf.workmanagement.api.WorkItemView(
                                (WorkItemId) arguments[0], "demo", "shop", "Do it",
                                dev.asf.workmanagement.api.WorkItemStatus.IN_PROGRESS, "specify", null, List.of(), 0,
                                new dev.asf.platform.kernel.WorkflowRef("simple", "2.0.0"), "ann", false, false,
                                requirement)));
    }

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

    /** The handler of a replay of a run of {@code ITEM}, which was requested at {@code requested}. */
    private FinishRunCommandHandler replaying(Instant requested) {
        repository.original = Run.createNew(
                new RunId(new UUID(0, 9)), repository.run.task(), new AgentVersionNumber(1, 0, 0));
        var replayId = RUN;
        repository.run = Run.createExistingReplay(
                Run.createExisting(
                        replayId,
                        new RunTask(
                                new WorkItemId(replayId.value()), "implement", "coder", "demo", "x", null,
                                new RunStart("abc", null, null, null)),
                        new AgentVersionNumber(1, 0, 0), RunStatus.RUNNING, 1, Instant.MAX, "hash", true, null,
                        null, null, dev.asf.agentexecution.core.domain.model.RunPurpose.REPLAY, null),
                repository.original.id(),
                "ops");
        var replays = new dev.asf.agentexecution.core.FakeReplays();
        replays.requestedAt = requested;
        return new FinishRunCommandHandler(
                repository,
                toolCalls,
                sandboxes,
                new SandboxCleaner(
                        sandboxes,
                        dev.asf.agentexecution.core.domain.port.SandboxRemovalRepository.NONE,
                        egressRequests),
                agents,
                new RunArtifacts(artifacts),
                new Specifications(artifacts, agents, workItems()),
                merges,
                workItems(),
                iterations(),
                dev.asf.agentexecution.core.domain.port.RunTimeline.NONE,
                java.time.Clock.systemUTC(),
                replays);
    }

    @Test
    void holdsTheSpecificationOfAReplayAgainstTheRequirementOfTheRepeatedWorkItem() {
        specifying();
        requirement = new dev.asf.workmanagement.api.WorkItemView.Requirement(
                1, 1, "t", List.of("AC-1", "AC-3"), null);
        var replaying = replaying(Instant.EPOCH);

        replaying.handle(new FinishRunCommand(RUN, 1, new RunOutcome.Succeeded("s", SPECIFICATION, null, SPECIFICATION)));

        var failed = (RunOutcome.Failed) repository.run.result();
        assertTrue(failed.reason().contains("AC-3"), failed.reason());
    }

    @Test
    void holdsThePlanOfAReplayAgainstTheSpecificationOfTheTimeOfTheRepeatedRun() {
        planning();
        // A second version, written after the repeated run was requested, asks for another criterion.
        var later = new UUID(0, 10);
        artifacts.store(new NewArtifact(
                later, ITEM, "specify", "specification", "1.0.0", null, 1, java.util.Map.of(),
                SPECIFICATION.replace("AC-2", "AC-7").getBytes()));
        artifacts.times.put(later, Instant.EPOCH.plusSeconds(20));
        var replaying = replaying(Instant.EPOCH.plusSeconds(10));
        var plan = plan(task("T1", "", "\"AC-1\",\"AC-2\""));

        replaying.handle(new FinishRunCommand(RUN, 1, new RunOutcome.Succeeded("s", plan, null, plan)));

        assertEquals(RunStatus.SUCCEEDED, repository.run.status(), String.valueOf(repository.run.result()));
    }

    @Test
    void storesADiagnosisAndFailsOneThatReportsDefects() {
        agents.produces = new dev.asf.agentexecution.core.domain.model.ProducedType("diagnosis", "1.0.0");
        agents.changes = ChangePolicy.DISCARD;
        var diagnosis = "{\"cause\":\"code\"}";

        handler.handle(new FinishRunCommand(RUN, 1, new RunOutcome.Succeeded("s", diagnosis, null, diagnosis)));

        assertEquals(RunStatus.SUCCEEDED, repository.run.status(), String.valueOf(repository.run.result()));
        assertEquals(List.of("diagnosis"), artifacts.stored.values().stream().map(a -> a.type()).toList());

        repository.run = Run.createExisting(
                RUN, repository.run.task(), new AgentVersionNumber(1, 0, 0), RunStatus.RUNNING, 1, Instant.MAX, "hash",
                false, null);
        handler.handle(new FinishRunCommand(RUN, 1, new RunOutcome.DefectsFound("s", diagnosis, null, diagnosis)));

        var failed = (RunOutcome.Failed) repository.run.result();
        assertTrue(failed.reason().contains("cannot report defects"), failed.reason());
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

    /** Requirement 118 with the open criterion AC-2 of two, 119 that was split already, and 120. */
    private void proposing() {
        agents.produces = new dev.asf.agentexecution.core.domain.model.ProducedType("scope-proposal", "1.0.0");
        agents.changes = ChangePolicy.DISCARD;
        candidates = List.of(
                new dev.asf.workmanagement.api.IterationApi.Candidate(118, List.of("AC-1", "AC-2"), List.of("AC-2"), false),
                new dev.asf.workmanagement.api.IterationApi.Candidate(119, List.of("AC-1"), List.of("AC-1"), true),
                new dev.asf.workmanagement.api.IterationApi.Candidate(120, List.of("AC-1"), List.of("AC-1"), false));
        repository.run = Run.createExisting(
                RUN, repository.run.task(), new AgentVersionNumber(1, 0, 0), RunStatus.RUNNING, 1, Instant.MAX, "hash",
                false, null);
    }

    private static String item(String id, String criterion, String... dependsOn) {
        return """
                {"id":"%s","title":"Do %s","description":"","criteria":["%s"],"dependsOn":[%s]}""".formatted(id, id, criterion,
                java.util.Arrays.stream(dependsOn).map(one -> '"' + one + '"')
                        .collect(java.util.stream.Collectors.joining(",")));
    }

    private static String judged(int number, boolean serves, String... items) {
        return """
                {"requirement":%d,"servesGoal":%b,"reason":"Because","workItems":[%s]}"""
                .formatted(number, serves, String.join(",", items));
    }

    private static String proposal(String... judged) {
        return "{\"summary\":\"S\",\"requirements\":[" + String.join(",", judged) + "]}";
    }

    private RunOutcome propose(String... judged) {
        proposing();
        var proposal = proposal(judged);
        handler.handle(new FinishRunCommand(RUN, 1, new RunOutcome.Succeeded("s", proposal, null, proposal)));
        return repository.run.result();
    }

    @Test
    void aProposalThatCannotBeAppliedFailsTheRun() {
        var others = new String[] {judged(119, true), judged(120, false)};
        var eleven = java.util.stream.IntStream.rangeClosed(1, 11)
                .mapToObj(i -> item("S" + i, "AC-2")).toArray(String[]::new);
        java.util.Map.of(
                        judged(118, true, item("S1", "AC-1")), "Requirement 118: no work item serves the criterion AC-2",
                        judged(118, true, item("S1", "AC-9")), "Requirement 118: the work item S1 serves AC-9",
                        judged(118, true, eleven), "Requirement 118: it must be split into 1 to 10 work items, not 11",
                        judged(118, true), "Requirement 118: it must be split into 1 to 10 work items, not 0",
                        judged(118, true, item("S1", "AC-2", "S2"), item("S2", "AC-2", "S1")),
                        "Requirement 118: work items depend on each other in a circle: S1, S2",
                        judged(118, true, item("S1", "AC-2", "S7")), "Requirement 118: the work item S1 depends on S7",
                        judged(77, true), "The proposal names requirement 77, which was not given",
                        judged(119, true), "The proposal judges requirement 119 twice")
                .forEach((first, expected) -> {
                    var failed = (RunOutcome.Failed) propose(first, others[0], others[1]);
                    assertTrue(failed.reason().startsWith(expected), failed.reason());
                    assertEquals(FailureCause.AGENT, failed.cause());
                });
        var missing = (RunOutcome.Failed) propose(others);
        assertEquals("The proposal leaves out requirement 118", missing.reason());
        assertTrue(artifacts.stored.isEmpty());
    }

    private RunOutcome draftNotes(RunOutcome written) {
        agents.produces = new dev.asf.agentexecution.core.domain.model.ProducedType("release-notes", "1.0.0");
        agents.changes = ChangePolicy.DISCARD;
        repository.run = Run.createExisting(
                RUN, repository.run.task(), new AgentVersionNumber(1, 0, 0), RunStatus.RUNNING, 1, Instant.MAX, "hash",
                false, null);
        handler.handle(new FinishRunCommand(RUN, 1, written));
        return repository.run.result();
    }

    private static final String NOTES = """
            {"summary":"S","sections":[{"title":"New","entries":[{"text":"Limits","workItems":["w"]}]}]}""";

    @Test
    void releaseNotesAreStoredWithoutASandbox() {
        var outcome = draftNotes(new RunOutcome.Succeeded("s", NOTES, null, NOTES));

        assertTrue(outcome instanceof RunOutcome.Succeeded, outcome.toString());
        assertEquals(List.of("release-notes"),
                artifacts.stored.values().stream().map(NewArtifact::type).toList());
        assertFalse(sandboxes.destroyed);
    }

    @Test
    void releaseNotesThatReportDefectsFailTheRun() {
        var failed = (RunOutcome.Failed) draftNotes(new RunOutcome.DefectsFound("s", NOTES, null, NOTES));

        assertEquals("An agent that writes release notes cannot report defects", failed.reason());
        assertTrue(artifacts.stored.isEmpty());
    }

    @Test
    void releaseNotesThatBreakTheirSchemaFailTheRun() {
        artifacts.rejections.put("release-notes", "The artifact of type release-notes@1.0.0 breaks its schema");

        var failed = (RunOutcome.Failed) draftNotes(new RunOutcome.Succeeded("s", "{}", null, "{}"));

        assertEquals("The artifact of type release-notes@1.0.0 breaks its schema", failed.reason());
        assertEquals(FailureCause.AGENT, failed.cause());
    }

    @Test
    void aValidProposalIsStoredWithoutASandbox() {
        // The covered criterion may be left out, and nobody asks how one is split that was split or does not serve.
        var outcome = propose(judged(118, true, item("S1", "AC-2"), item("S2", "AC-1", "S1")), judged(119, true),
                judged(120, false));

        assertTrue(outcome instanceof RunOutcome.Succeeded, outcome.toString());
        assertEquals(List.of("scope-proposal"),
                artifacts.stored.values().stream().map(NewArtifact::type).toList());
        assertFalse(sandboxes.destroyed);
    }

    @Test
    void aSpecificationKeepsTheCriteriaOfItsRequirement() {
        specifying();
        // Two of three, and AC-2 is one of its own: that is allowed. A renamed one is a missing one.
        for (var refused : java.util.Map.of(
                        List.of("AC-1", "AC-3"), "AC-3", List.of("ac-1", "AC-2"), "ac-1").entrySet()) {
            requirement = new dev.asf.workmanagement.api.WorkItemView.Requirement(118, 3, "S1", refused.getKey(), null);
            handler.handle(new FinishRunCommand(
                    RUN, 1, new RunOutcome.Succeeded("s", SPECIFICATION, null, SPECIFICATION)));
            assertEquals(
                    new RunOutcome.Failed(
                            "The specification leaves out criteria of the requirement: " + refused.getValue(),
                            FailureCause.AGENT),
                    repository.run.result());
            assertTrue(artifacts.stored.isEmpty());
            repository.reopen();
        }

        requirement = new dev.asf.workmanagement.api.WorkItemView.Requirement(118, 3, "S1", List.of("AC-1"), null);
        handler.handle(new FinishRunCommand(RUN, 1, new RunOutcome.Succeeded("s", SPECIFICATION, null, SPECIFICATION)));
        assertEquals(1, artifacts.stored.size());
    }

    @Test
    void aSpecificationOfWorkOfACampaignKeepsTheCriteriaOfItsBrief() {
        specifying();
        brief = brief(false, "AC-1", "C9");
        handler.handle(new FinishRunCommand(RUN, 1, new RunOutcome.Succeeded("s", SPECIFICATION, null, SPECIFICATION)));
        assertEquals(
                new RunOutcome.Failed("The specification leaves out criteria of the brief: C9", FailureCause.AGENT),
                repository.run.result());
        assertTrue(artifacts.stored.isEmpty());
        repository.reopen();

        // With a further one of its own it is kept.
        brief = brief(false, "AC-1");
        handler.handle(new FinishRunCommand(RUN, 1, new RunOutcome.Succeeded("s", SPECIFICATION, null, SPECIFICATION)));
        assertEquals(1, artifacts.stored.size());
    }

    private static dev.asf.workmanagement.api.BriefView brief(boolean fromBrief, String... ids) {
        return new dev.asf.workmanagement.api.BriefView(
                UUID.randomUUID(), fromBrief, "Title", "Do it",
                java.util.Arrays.stream(ids)
                        .map(id -> new dev.asf.workmanagement.api.BriefView.Criterion(id, "It works"))
                        .toList(),
                "digest", "ops", Instant.EPOCH);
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

    private static final WorkItemId ITEM = new WorkItemId(new UUID(0, 2));

    private static String task(String id, String dependsOn, String criteria) {
        return """
                {"id":"%s","title":"t","description":"d","dependsOn":[%s],"criteria":[%s],"areas":["src"]}"""
                .formatted(id, dependsOn, criteria);
    }

    private static String plan(String... tasks) {
        return "{\"summary\":\"s\",\"tasks\":[" + String.join(",", tasks) + "]}";
    }

    private void planning() {
        agents.produces = new dev.asf.agentexecution.core.domain.model.ProducedType("plan", "1.0.0");
        agents.changes = ChangePolicy.DISCARD;
        sandboxes.changes = Optional.of(new ChangeSet("abc", Patch.of("what the planner wrote".getBytes())));
        artifacts.store(new NewArtifact(
                new UUID(0, 8), ITEM, "specify", "specification", "1.0.0", null, 1, java.util.Map.of(),
                SPECIFICATION.getBytes()));
    }

    private RunOutcome finish(String report) {
        repository.reopen();
        handler.handle(new FinishRunCommand(RUN, 1, new RunOutcome.Succeeded("s", report, null, report)));
        return repository.run.result();
    }

    private List<String> storedTypes() {
        return artifacts.stored.values().stream().map(NewArtifact::type).toList();
    }

    @Test
    void holdsThePlanOfWorkFromABriefAgainstItsCriteria() {
        planning();
        artifacts.stored.clear();
        brief = brief(true, "AC-1", "AC-2", "C9");

        var outcome = finish(plan(task("T1", "", "\"AC-1\",\"AC-2\"")));

        assertTrue(outcome instanceof RunOutcome.Failed failed && failed.reason().contains("C9"), outcome.toString());
    }

    @Test
    void storesAPlanWithTheCommitThatItWasMadeOnAndNothingThatThePlannerWrote() {
        planning();
        var plan = plan(task("T1", "", "\"AC-1\""), task("T2", "\"T1\"", "\"AC-2\""));

        finish(plan);
        var outcome = finish(plan);

        assertEquals(RunStatus.SUCCEEDED, repository.run.status(), outcome.toString());
        assertEquals(List.of("specification", "plan"), storedTypes());
        var details = new dev.asf.agentexecution.core.StageReports(artifacts).plan(ITEM).orElseThrow();
        assertEquals("abc", details.baseCommit());
        assertEquals(RUN, details.runId());
        assertEquals(List.of("T1"), details.content().tasks().getLast().dependsOn());
    }

    @Test
    void failsARunWhosePlanCannotBeCarriedOutNamesTheReasonAndStoresNothing() {
        planning();
        var all = "\"AC-1\",\"AC-2\"";
        var thirteen = java.util.stream.IntStream.rangeClosed(1, 13)
                .mapToObj(i -> task("T" + i, "", all))
                .toArray(String[]::new);
        var wrong = java.util.Map.of(
                plan(), "has no tasks",
                plan(thirteen), "has 13 tasks",
                plan(task("T1", "", all), task("T1", "", all)), "two tasks with the ID T1",
                plan(task("T1", "\"T7\"", all)), "T1 of the plan depends on T7",
                plan(task("T0", "", all), task("T1", "\"T2\"", all), task("T2", "\"T1\"", all)), "circle, so none of them can start: T1, T2",
                plan(task("T1", "\"T1\"", all)), "circle, so none of them can start: T1",
                plan(task("T1", "", "\"AC-1\"")), "acceptance criterion AC-2",
                plan(task("a/b", "", all)), "'a/b'",
                plan(task("T1", "", all).replace("\"t\"", "\" \"")), "T1 of the plan has no title");
        wrong.forEach((report, reason) -> {
            var failed = (RunOutcome.Failed) finish(report);

            assertTrue(failed.reason().contains(reason), failed.reason());
            assertEquals(FailureCause.AGENT, failed.cause());
            assertEquals(List.of("specification"), storedTypes());
        });
    }

    @Test
    void takesNoPlanFromARunThatNeverOpenedItsSandboxOrThatReportsDefects() {
        planning();
        var plan = plan(task("T1", "", "\"AC-1\",\"AC-2\""));
        repository.run = Run.createExisting(
                RUN, repository.run.task(), new AgentVersionNumber(1, 0, 0), RunStatus.RUNNING, 1, Instant.MAX, "hash",
                false, null);
        handler.handle(new FinishRunCommand(RUN, 1, new RunOutcome.Succeeded("s", plan, null, plan)));
        assertTrue(((RunOutcome.Failed) repository.run.result()).reason().contains("without looking at the repository"));

        repository.reopen();
        handler.handle(new FinishRunCommand(RUN, 1, new RunOutcome.DefectsFound("s", plan, null, plan)));
        assertTrue(((RunOutcome.Failed) repository.run.result()).reason().contains("cannot report defects"));
        assertEquals(List.of("specification"), storedTypes());
    }

    @Test
    void storesTheChangeAndTheReportOfATaskApartFromThoseOfTheWorkItem() {
        repository.run = ofTask(new RunStart("abc", null, null, null));
        sandboxes.changes = Optional.of(new ChangeSet("abc", Patch.of("diff".getBytes())));

        handler.handle(new FinishRunCommand(RUN, 1, SUCCESS));

        assertEquals(List.of("report", "task-change-set"), storedTypes());
        assertEquals(
                java.util.Set.of("implement/T1"),
                artifacts.stored.values().stream().map(NewArtifact::stage).collect(java.util.stream.Collectors.toSet()));
        assertTrue(new dev.asf.agentexecution.core.StageReports(artifacts).changes(ITEM).isEmpty());
    }

    private static Run ofTask(RunStart start) {
        return Run.createExisting(
                RUN,
                new RunTask(ITEM, "implement", "coder", "demo", "Do it", "T1", start),
                new AgentVersionNumber(1, 0, 0), RunStatus.RUNNING, 1, Instant.MAX, "hash", true, null);
    }

    private static Patch adding(String path, String line) {
        return Patch.of("""
                diff --git a/%1$s b/%1$s
                new file mode 100644
                index 0000000..1111111
                --- /dev/null
                +++ b/%1$s
                @@ -0,0 +1 @@
                +%2$s
                """.formatted(path, line).getBytes());
    }

    @Test
    void failsARunThatLeavesMarkersInAFileInConflictAndNoOther() {
        var merge = new UUID(0, 7);
        var start = new RunStart("abc", new UUID(0, 6), "sha", merge);
        merges.stored.put(merge, TaskMerge.createExisting(
                merge, ITEM, "implement", "T1", new RunId(new UUID(0, 5)), "demo",
                dev.asf.agentexecution.core.domain.model.TaskMergeStatus.CONFLICT, 1, Instant.EPOCH,
                new RunStart("abc", new UUID(0, 6), "sha", null), List.of("a.txt")));
        for (var marker : List.of("<<<<<<< HEAD", ">>>>>>> 1234 (state)", "||||||| base")) {
            repository.run = ofTask(start);
            sandboxes.changes = Optional.of(new ChangeSet("abc", adding("a.txt", marker)));

            handler.handle(new FinishRunCommand(RUN, 1, SUCCESS));

            assertEquals(
                    new RunOutcome.Failed("Conflict markers are left in a.txt", FailureCause.AGENT),
                    repository.run.result());
            assertTrue(artifacts.stored.isEmpty());
        }
        for (var allowed : List.of(adding("a.txt", "======="), adding("git.md", "<<<<<<< HEAD"))) {
            repository.run = ofTask(start);
            sandboxes.changes = Optional.of(new ChangeSet("abc", allowed));

            handler.handle(new FinishRunCommand(RUN, 1, SUCCESS));

            assertEquals(SUCCESS, repository.run.result());
        }
    }

    @Test
    void failsARunThatNeverLookedAtTheConflictThatItHadToResolve() {
        repository.run = Run.createExisting(
                RUN,
                ofTask(new RunStart("abc", new UUID(0, 6), "sha", new UUID(0, 7))).task(),
                new AgentVersionNumber(1, 0, 0), RunStatus.RUNNING, 1, Instant.MAX, "hash", false, null);

        handler.handle(new FinishRunCommand(RUN, 1, SUCCESS));

        assertEquals(RunStatus.FAILED, repository.run.status());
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

        /** The run that a replay repeats. */
        Run original;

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
            if (original != null && id.equals(original.id())) {
                return Optional.of(original);
            }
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
