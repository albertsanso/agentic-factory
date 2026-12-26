package dev.asf.agentexecution.core.application.requestreplay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.FakeArtifacts;
import dev.asf.agentexecution.core.FakeReplays;
import dev.asf.agentexecution.core.FakeRuns;
import dev.asf.agentexecution.core.InMemoryVersions;
import dev.asf.agentexecution.core.ReplayRejection;
import dev.asf.agentexecution.core.Replayability;
import dev.asf.agentexecution.core.StageReports;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ContextPack;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunOutcome;
import dev.asf.agentexecution.core.domain.model.RunPurpose;
import dev.asf.agentexecution.core.domain.model.RunRecords;
import dev.asf.agentexecution.core.domain.model.RunStart;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.model.VersionApproval;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RequestReplayCommandHandlerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    private final RunId repeated = new RunId(UUID.randomUUID());
    private final RunId replayId = new RunId(UUID.randomUUID());
    private final WorkItemId work = new WorkItemId(UUID.randomUUID());
    private final FakeReplays replays = new FakeReplays();
    private final InMemoryVersions versions = InMemoryVersions.of("coder", "1.0.0");
    private final FakeRuns runs = new FakeRuns(ended(RunPurpose.WORK, "1.0.0"));
    private String commit = "abc";

    private Run ended(RunPurpose purpose, String version) {
        var run = Run.createExisting(
                repeated,
                new RunTask(work, "implement", "coder", "demo", "Do it"),
                AgentVersionNumber.parse(version),
                dev.asf.agentexecution.core.domain.model.RunStatus.SUCCEEDED,
                1,
                null,
                null,
                true,
                new RunOutcome.Succeeded("s", "o"),
                NOW,
                NOW,
                purpose,
                NOW);
        return run;
    }

    private org.albertsanso.commons.command.DomainCommandResponse request() {
        var reports = new StageReports(new FakeArtifacts());
        return new RequestReplayCommandHandler(
                        runs,
                        _ -> new RunRecords(
                                NOW, List.of(), List.of(), List.of(), List.of(),
                                commit == null
                                        ? List.of()
                                        : List.of(new RunRecords.Context(
                                                new ContextPack(repeated, 1, commit, 0, List.of(), null), NOW))),
                        new Replayability(versions, reports, replays),
                        replays)
                .handle(new RequestReplayCommand(repeated, replayId, "ops"));
    }

    private String refusal() {
        var response = request();
        assertFalse(response.isSuccess());
        assertTrue(replays.stored.isEmpty());
        return ((ReplayRejection.Refused) response.getResponse()).reason();
    }

    @Test
    void copiesTheTaskAndTheVersionAndPinsTheStart() {
        assertTrue(request().isSuccess());

        var replay = replays.stored.getFirst();
        assertEquals(replayId, replay.id());
        assertEquals(replayId.value(), replay.task().workItemId().value());
        assertEquals("Do it", replay.task().instructions());
        assertEquals(new RunStart("abc", null, null, null), replay.task().start());
        assertEquals(repeated, replay.replayOf());
        assertEquals("ops", replay.requestedBy());
        assertEquals(AgentVersionNumber.parse("1.0.0"), replay.agentVersion());
    }

    @Test
    void refusesARunThatHasNotEnded() {
        runs.run = Run.createNew(
                repeated, new RunTask(work, "implement", "coder", "demo", "x"), AgentVersionNumber.parse("1.0.0"));

        assertEquals("The run has not ended", refusal());
    }

    @Test
    void refusesWhatWasNoWorkOnAWorkItemAndAReplay() {
        for (var purpose : List.of(RunPurpose.TRIAL, RunPurpose.PROPOSAL)) {
            runs.run = ended(purpose, "1.0.0");
            assertEquals("Only a run of work on a work item can be replayed", refusal());
        }
        runs.run = ended(RunPurpose.REPLAY, "1.0.0");
        assertEquals("A replay cannot be replayed: replay the run that it repeats", refusal());
    }

    @Test
    void refusesARunWhoseStartNobodyRecorded() {
        commit = null;

        assertEquals("It is not recorded from which commit the run started", refusal());
    }

    @Test
    void refusesAVersionThatNoRunMayUse() {
        versions.versions.add(InMemoryVersions.published("coder", "1.0.1000", VersionApproval.DECLINED));
        runs.run = ended(RunPurpose.WORK, "1.0.1000");

        assertEquals("coder@1.0.1000 was declined by bob", refusal());
    }

    @Test
    void refusesASecondOneAndNamesTheFirst() {
        replays.unfinished = new RunId(UUID.randomUUID());

        assertEquals(
                "Replay " + replays.unfinished.value() + " of this run is still waiting or running", refusal());
    }
}
