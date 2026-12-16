package dev.asf.agentexecution.core.application.admittoolcall;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.FakeToolCalls;
import dev.asf.agentexecution.core.ToolCallAdmission;
import dev.asf.agentexecution.core.application.finishtoolcall.FinishToolCallCommand;
import dev.asf.agentexecution.core.application.finishtoolcall.FinishToolCallCommandHandler;
import dev.asf.agentexecution.core.domain.event.ToolInvokedEvent;
import dev.asf.agentexecution.core.domain.model.ContentDigest;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunStatus;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.model.ToolCall;
import dev.asf.agentexecution.core.domain.model.ToolCallDecision;
import dev.asf.agentexecution.core.domain.model.ToolCallOutcome;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AdmitToolCallCommandHandlerTest {

    private static final RunId RUN = new RunId(new UUID(0, 1));
    private static final ContentDigest ARGUMENTS = new ContentDigest(12, "aa");
    private static final ContentDigest RESULT = new ContentDigest(7, "bb");

    private final FakeToolCalls calls = new FakeToolCalls();
    private final Run run = Run.createExisting(
            RUN,
            new RunTask(new WorkItemId(new UUID(0, 9)), "implement", "coder", "demo", "Do it"),
            new AgentVersionNumber(1, 0, 0),
            RunStatus.RUNNING,
            2,
            Instant.MAX,
            "hash",
            true,
            null,
            null);
    /** Only finding the run is used. */
    private final RunRepository runs = (RunRepository) Proxy.newProxyInstance(
            RunRepository.class.getClassLoader(), new Class<?>[] {RunRepository.class}, (_, method, arguments) -> {
                if (!method.getName().equals("find")) {
                    throw new UnsupportedOperationException(method.getName());
                }
                return Optional.of(run()).filter(found -> found.id().equals(arguments[0]));
            });

    @Test
    void admitsACallUnderTheLimitAndRecordsNoEventYet() {
        var admission = admit("a", 2, null, 2);

        assertInstanceOf(ToolCallAdmission.Admitted.class, admission);
        var call = calls.stored.getFirst();
        assertEquals(ToolCallDecision.ALLOWED, call.decision());
        assertEquals(ARGUMENTS, call.arguments());
        assertEquals(0, call.getEvents().size());
    }

    @Test
    void deniesTheCallOverTheLimitWithTheLimitInTheReason() {
        admit("a", 2, null, 1);

        var admission = assertInstanceOf(ToolCallAdmission.Denied.class, admit("b", 2, null, 1));

        assertTrue(admission.reason().contains("limit of 1 tool calls"), admission.reason());
        assertEquals(2, calls.stored.size());
    }

    @Test
    void recordsACallThatTheCallerDeniesAndCountsIt() {
        var admission = assertInstanceOf(ToolCallAdmission.Denied.class, admit("a", 2, "Not yours", 1));

        assertEquals("Not yours", admission.reason());
        var call = calls.stored.getFirst();
        assertEquals(ToolCallDecision.DENIED, call.decision());
        var event = (ToolInvokedEvent) call.getEvents().getFirst();
        assertEquals("Not yours", event.reason());
        assertInstanceOf(ToolCallAdmission.Denied.class, admit("b", 2, null, 1));
    }

    @Test
    void replaysAFinishedKeyWithoutCountingIt() {
        finish(admitted("a"), ToolCallOutcome.ERROR, "no such file");

        assertEquals(new ToolCallAdmission.Replay("no such file", true), admit("a", 2, null, 1));
        assertEquals(1, calls.stored.size());
    }

    @Test
    void repeatsADenialForTheSameKeyWithoutCountingIt() {
        admit("a", 2, "Not yours", 5);

        assertEquals(new ToolCallAdmission.Denied("Not yours"), admit("a", 2, null, 5));
        assertEquals(1, calls.stored.size());
    }

    @Test
    void answersUnknownForAKeyThatHasNoOutcome() {
        admitted("a");

        assertEquals(new ToolCallAdmission.Unknown(), admit("a", 2, null, 5));
        assertEquals(1, calls.stored.size());
    }

    @Test
    void answersUnknownForAKeyWhoseToolBroke() {
        finish(admitted("a"), ToolCallOutcome.BROKE, null);

        assertEquals(new ToolCallAdmission.Unknown(), admit("a", 2, null, 5));
    }

    @Test
    void neverReplaysACallWithoutAKey() {
        finish(admitted(null), ToolCallOutcome.OK, "done");

        assertInstanceOf(ToolCallAdmission.Admitted.class, admit(null, 2, null, 5));
        assertEquals(2, calls.stored.size());
    }

    @Test
    void countsAndKeysCallsPerAttempt() {
        finish(admitted("a"), ToolCallOutcome.OK, "done");

        assertInstanceOf(ToolCallAdmission.Admitted.class, admit("a", 3, null, 1));
    }

    @Test
    void changesNothingWhenAFinishIsRepeated() {
        var id = admitted("a");
        finish(id, ToolCallOutcome.OK, "done");
        finish(id, ToolCallOutcome.ERROR, "other");

        var call = calls.stored.getFirst();
        assertEquals(ToolCallOutcome.OK, call.outcome());
        assertEquals("done", calls.results.get(id));
        assertEquals(1, call.getEvents().size());
    }

    @Test
    void keepsNoResultOfAnAttemptThatNoLongerRuns() {
        var id = ((ToolCallAdmission.Admitted) admit("a", 1, null, 5)).id();
        finish(id, ToolCallOutcome.OK, "done");

        assertNull(calls.results.get(id));
        assertEquals(ToolCallOutcome.OK, calls.stored.getFirst().outcome());
    }

    @Test
    void refusesAnUnknownRun() {
        var response = handler().handle(new AdmitToolCallCommand(
                new RunId(new UUID(0, 2)), 1, "a", "read_file", ARGUMENTS, null, 5));

        assertFalse(response.isSuccess());
        assertEquals(java.util.List.<ToolCall>of(), calls.stored);
    }

    @Test
    void refusesToFinishACallThatTheRunDoesNotHave() {
        var id = admitted("a");

        var response = new FinishToolCallCommandHandler(runs, calls).handle(new FinishToolCallCommand(
                id, new RunId(new UUID(0, 2)), ToolCallOutcome.OK, Duration.ZERO, RESULT, "done"));

        assertFalse(response.isSuccess());
        assertNull(calls.stored.getFirst().outcome());
    }

    private Run run() {
        return run;
    }

    private AdmitToolCallCommandHandler handler() {
        return new AdmitToolCallCommandHandler(runs, calls, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
    }

    private ToolCallAdmission admit(String callId, int attempt, String denial, int limit) {
        var response = handler().handle(new AdmitToolCallCommand(
                RUN, attempt, callId, "read_file", ARGUMENTS, denial, limit));
        assertTrue(response.isSuccess());
        return (ToolCallAdmission) response.getResponse();
    }

    private UUID admitted(String callId) {
        return ((ToolCallAdmission.Admitted) admit(callId, 2, null, 5)).id();
    }

    private void finish(UUID id, ToolCallOutcome outcome, String result) {
        assertTrue(new FinishToolCallCommandHandler(runs, calls)
                .handle(new FinishToolCallCommand(
                        id, RUN, outcome, Duration.ofMillis(3), result == null ? null : RESULT, result))
                .isSuccess());
    }
}
