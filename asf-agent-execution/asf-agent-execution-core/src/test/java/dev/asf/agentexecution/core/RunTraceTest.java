package dev.asf.agentexecution.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ContentDigest;
import dev.asf.agentexecution.core.domain.model.ContextPack;
import dev.asf.agentexecution.core.domain.model.EgressRequest;
import dev.asf.agentexecution.core.domain.model.ModelUsage;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunOutcome;
import dev.asf.agentexecution.core.domain.model.RunPurpose;
import dev.asf.agentexecution.core.domain.model.RunRecords;
import dev.asf.agentexecution.core.domain.model.RunStatus;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.model.ToolCall;
import dev.asf.knowledge.api.ArtifactRecord;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RunTraceTest {

    private static final Instant T0 = Instant.parse("2026-01-01T10:00:00Z");
    private static final RunId ID = new RunId(UUID.randomUUID());
    private static final WorkItemId WORK = new WorkItemId(UUID.randomUUID());

    private static Instant at(long seconds) {
        return T0.plusSeconds(seconds);
    }

    private static Run run(RunStatus status, int attempts) {
        return Run.createExisting(
                ID,
                new RunTask(WORK, "implement", "coder", "demo", "Do it"),
                AgentVersionNumber.parse("1.0.0"),
                status,
                attempts,
                status == RunStatus.RUNNING ? at(1000) : null,
                "hash",
                false,
                status == RunStatus.SUCCEEDED ? new RunOutcome.Succeeded("done", "out") : null,
                at(0),
                at(0),
                RunPurpose.WORK,
                status == RunStatus.RUNNING ? null : at(100));
    }

    private static RunRecords records(
            List<RunRecords.Attempt> attempts,
            List<RunRecords.Call> calls,
            List<ToolCall> tools,
            List<EgressRequest> requests,
            List<RunRecords.Context> contexts) {
        return new RunRecords(at(0), attempts, calls, tools, requests, contexts);
    }

    private static RunRecords.Call call(Integer attempt, long seconds, String cost, boolean shortened) {
        return new RunRecords.Call(
                UUID.randomUUID(),
                attempt,
                at(seconds),
                List.of(new ModelUsage("m", 10, 20, 10, 60, 5, cost == null ? null : new BigDecimal(cost))),
                shortened);
    }

    private static ToolCall tool(int attempt, long seconds, boolean denied) {
        var arguments = new ContentDigest(3, "ab");
        return denied
                ? ToolCall.denied(UUID.randomUUID(), ID, attempt, "d", "write", arguments, "rule x", at(seconds))
                : ToolCall.allowed(UUID.randomUUID(), ID, attempt, "c", "read", arguments, at(seconds));
    }

    private static EgressRequest refused(int attempt, long sequence, UUID toolCall, long seconds) {
        return new EgressRequest(ID, attempt, sequence, toolCall, at(seconds), "evil.test", 443, "REFUSED", "not allowed");
    }

    private static List<String> kinds(List<RunTrace.Step> steps) {
        return steps.stream().map(step -> step.kind().name()).toList();
    }

    @Test
    void ordersStepsAtTheSameTimeByKindAndKeepsAttemptsApart() {
        var context = new RunRecords.Context(new ContextPack(ID, 1, "abc", 7, List.of(), null), at(1));
        var artifact = new ArtifactRecord(
                UUID.randomUUID(), WORK, "implement", "report", 1, ID, 2, "1.0.0", "ff", 9, Map.of(), at(60));
        var merged = new ArtifactRecord(
                UUID.randomUUID(), WORK, "implement", "change-set", 1, ID, 0, "2.0.0", "ee", 9, Map.of(), at(70));
        var trace = RunTrace.of(
                run(RunStatus.SUCCEEDED, 2),
                records(
                        List.of(new RunRecords.Attempt(1, at(0), at(10)), new RunRecords.Attempt(2, at(40), at(70))),
                        List.of(call(1, 1, "0.1", false), call(2, 41, "0.2", false)),
                        List.of(tool(1, 1, false), tool(2, 42, true)),
                        List.of(),
                        List.of(context)),
                List.of(artifact, merged),
                false,
                at(500));

        assertEquals(List.of("CONTEXT", "MODEL", "TOOL"), kinds(trace.attempts().get(0).steps()));
        assertEquals(List.of("MODEL", "POLICY", "ARTIFACT"), kinds(trace.attempts().get(1).steps()));
        assertEquals("LEASE_LOST", trace.attempts().get(0).outcome());
        assertEquals("SUCCEEDED", trace.attempts().get(1).outcome());
        assertEquals(1000L, trace.attempts().get(1).steps().get(0).offsetMillis());
        // The half minute between the attempts does not count.
        assertEquals(40_000L, trace.totals().durationMillis());
        assertEquals(200, trace.totals().inputTokens());
        assertEquals(120.0 / 200, trace.totals().cacheShare(), 1e-9);
        assertEquals(new BigDecimal("0.3"), trace.totals().costUsd());
        assertTrue(trace.totals().costComplete());
        assertEquals(2, trace.totals().modelCalls());
        assertEquals(2, trace.totals().toolCalls());
        assertEquals(1, trace.totals().deniedCalls());
        assertEquals(WORK.value(), trace.workItemId());
        assertNull(trace.subjectId());
    }

    @Test
    void listsACallWithoutAnAttemptApartAndSaysThatAConversationWasShortened() {
        var trace = RunTrace.of(
                run(RunStatus.SUCCEEDED, 2),
                records(
                        List.of(new RunRecords.Attempt(2, at(40), at(70))),
                        List.of(call(null, 1, null, false), call(2, 41, "0.2", true)),
                        List.of(),
                        List.of(),
                        List.of()),
                List.of(),
                false,
                at(500));

        assertEquals(1, trace.unknownAttempt().size());
        assertNull(trace.unknownAttempt().getFirst().offsetMillis());
        assertEquals("SHORTENED", trace.attempts().get(1).steps().getFirst().outcome());
        assertTrue(trace.attempts().get(1).steps().getFirst().model().shortened());
        assertFalse(trace.totals().costComplete());
        // The start of the first attempt is not recorded.
        assertNull(trace.totals().durationMillis());
        assertFalse(trace.attempts().get(0).startKnown());
        assertNull(trace.attempts().get(0).startedAt());
    }

    @Test
    void countsAnAttemptWithoutAStartFromItsFirstStep() {
        var trace = RunTrace.of(
                run(RunStatus.SUCCEEDED, 1),
                records(List.of(), List.of(call(1, 30, "0.1", false)), List.of(tool(1, 32, false)), List.of(), List.of()),
                List.of(),
                false,
                at(500));

        var attempt = trace.attempts().getFirst();
        assertEquals(at(30), attempt.startedAt());
        assertFalse(attempt.startKnown());
        assertEquals(2000L, attempt.steps().get(1).offsetMillis());
        assertNull(trace.totals().durationMillis());
    }

    @Test
    void showsRefusedRequestsAsPolicyStepsWithTheToolCallThatCausedThemIfKnown() {
        var caused = tool(1, 5, false);
        var allowed = new EgressRequest(ID, 1, 3, null, at(8), "ok.test", 443, "ALLOWED", "listed");
        var trace = RunTrace.of(
                run(RunStatus.RUNNING, 1),
                records(
                        List.of(new RunRecords.Attempt(1, at(0), null)),
                        List.of(),
                        List.of(caused),
                        List.of(refused(1, 1, caused.id(), 6), refused(1, 2, null, 7), allowed),
                        List.of()),
                List.of(),
                false,
                at(90));

        var steps = trace.attempts().getFirst().steps();
        assertEquals(List.of("TOOL", "POLICY", "POLICY"), kinds(steps));
        assertEquals("RUNNING", steps.getFirst().outcome());
        assertEquals(caused.id().toString(), steps.get(1).refusal().toolStepId());
        assertEquals("1:1", steps.get(1).id());
        assertNull(steps.get(2).refusal().toolStepId());
        assertEquals("evil.test:443", steps.get(2).name());
        // A run in progress lasts until now.
        assertEquals(90_000L, trace.totals().durationMillis());
        assertEquals("RUNNING", trace.attempts().getFirst().outcome());
        assertEquals(0, trace.totals().deniedCalls());
    }
}
