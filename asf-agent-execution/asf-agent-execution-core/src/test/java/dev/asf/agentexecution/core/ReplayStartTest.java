package dev.asf.agentexecution.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ContextPack;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunRecords;
import dev.asf.agentexecution.core.domain.model.RunStart;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.knowledge.api.ArtifactRecord;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReplayStartTest {

    private static final Instant REQUESTED = Instant.parse("2026-01-01T10:00:00Z");

    private final RunId id = new RunId(UUID.randomUUID());
    private final WorkItemId work = new WorkItemId(UUID.randomUUID());

    private Run run(RunStart pinned) {
        return Run.createNew(
                id,
                new RunTask(work, "implement", "coder", "demo", "x", pinned == null ? null : "T1", pinned),
                AgentVersionNumber.parse("1.0.0"));
    }

    private ArtifactRecord change(String commit, long secondsFromRequest, RunId run, int attempt, boolean threeWay) {
        return new ArtifactRecord(
                UUID.randomUUID(), work, "implement", "change-set", 1, run, attempt, "2.0.0", commit + "-sha", 1,
                Map.of("baseCommit", commit, "threeWay", String.valueOf(threeWay)),
                REQUESTED.plusSeconds(secondsFromRequest));
    }

    private RunRecords.Context context(int attempt, String commit) {
        return new RunRecords.Context(
                new ContextPack(id, attempt, commit, 0, List.of(), commit == null ? "no repository" : null), REQUESTED);
    }

    @Test
    void takesTheNewestChangeSetFromBeforeTheRunWasRequested() {
        var before = change("older", -20, null, 0, false);
        var newest = change("base", -10, null, 0, true);
        var after = change("later", 10, id, 1, false);

        var start = ReplayStart.of(run(null), REQUESTED, List.of(before, newest, after), List.of(context(1, "ctx")))
                .orElseThrow();

        // An imported change may need a three-way merge.
        assertEquals(new RunStart("base", newest.id(), "base-sha", null, true), start);
    }

    @Test
    void thenTheCommitOfTheContextPackOfTheLastAttemptThatHadOne() {
        var start = ReplayStart.of(
                        run(null),
                        REQUESTED,
                        List.of(change("later", 10, id, 1, false)),
                        List.of(context(1, "first"), context(2, "second"), context(3, null)))
                .orElseThrow();

        assertEquals(new RunStart("second", null, null, null), start);
    }

    @Test
    void thenTheBaseCommitOfTheChangeSetThatTheRunMade() {
        var other = change("other", 5, new RunId(UUID.randomUUID()), 1, false);
        var merged = change("merged", 6, id, 0, false);
        var own = change("own", 10, id, 1, false);

        var start = ReplayStart.of(run(null), REQUESTED, List.of(other, merged, own), List.of(context(1, null)))
                .orElseThrow();

        assertEquals(new RunStart("own", null, null, null), start);
    }

    @Test
    void elseNothingSaysWhereItStarted() {
        assertTrue(ReplayStart.of(run(null), REQUESTED, List.of(), List.of()).isEmpty());
    }

    @Test
    void aRunOfATaskOrOfAConflictHasItsStartStored() {
        for (var pinned : List.of(
                new RunStart("task", UUID.randomUUID(), "sha", null),
                new RunStart("conflict", UUID.randomUUID(), "sha", UUID.randomUUID()))) {
            var start = ReplayStart.of(
                    run(pinned), REQUESTED, List.of(change("newer", -1, null, 0, false)), List.of());

            assertEquals(pinned, start.orElseThrow());
        }
    }
}
