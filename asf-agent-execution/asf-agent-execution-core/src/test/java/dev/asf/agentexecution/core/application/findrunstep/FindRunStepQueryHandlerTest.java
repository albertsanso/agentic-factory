package dev.asf.agentexecution.core.application.findrunstep;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.FakeArtifacts;
import dev.asf.agentexecution.core.FakeRuns;
import dev.asf.agentexecution.core.RunTrace;
import dev.asf.agentexecution.core.StepContent;
import dev.asf.agentexecution.core.Transcript;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ContentDigest;
import dev.asf.agentexecution.core.domain.model.ModelUsage;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunRecords;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.model.ToolCall;
import dev.asf.agentexecution.core.domain.port.TranscriptRepository;
import dev.asf.knowledge.api.NewArtifact;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.junit.jupiter.api.Test;

class FindRunStepQueryHandlerTest {

    private static final Instant NOW = Instant.parse("2026-01-02T10:00:00Z");

    private final RunId id = new RunId(UUID.randomUUID());
    private final WorkItemId work = new WorkItemId(UUID.randomUUID());
    private final Run run = Run.createNew(
            id, new RunTask(work, "implement", "coder", "demo", "Do it"), AgentVersionNumber.parse("1.0.0"));
    private final List<RunRecords.Call> calls = new ArrayList<>();
    private final List<ToolCall> tools = new ArrayList<>();
    private final List<Transcript.Entry> entries = new ArrayList<>();
    private final FakeArtifacts artifacts = new FakeArtifacts();
    private boolean ended;

    private FindRunStepQueryHandler handler() {
        var transcripts = new TranscriptRepository() {
            @Override
            public Transcript transcript(RunId runId, Instant cutoff) {
                return new Transcript(
                        runId,
                        entries.isEmpty()
                                ? List.of()
                                : List.of(new Transcript.AttemptTranscript(1, List.copyOf(entries))));
            }

            @Override
            public List<Transcript.Entry> attempt(RunId runId, int attempt, Instant cutoff) {
                return attempt == 1 ? List.copyOf(entries) : List.of();
            }

            @Override
            public boolean ended(WorkItemId workItemId, Instant cutoff) {
                return ended;
            }

            @Override
            public void markEnded(WorkItemId workItemId, Instant endedAt) {}

            @Override
            public int deleteEndedUntil(Instant cutoff, int limit) {
                return 0;
            }
        };
        return new FindRunStepQueryHandler(
                new FakeRuns(run),
                _ -> new RunRecords(NOW, List.of(), calls, tools, List.of(), List.of()),
                transcripts,
                artifacts,
                Clock.fixed(NOW, ZoneOffset.UTC),
                Duration.ofDays(90));
    }

    private UUID modelCall(String body, String omitted) {
        var callId = UUID.randomUUID();
        calls.add(new RunRecords.Call(
                callId, 1, NOW, List.of(new ModelUsage("m", 1, 0, 0, 0, 1, null)), false));
        entries.add(new Transcript.Entry(callId, NOW, entries.size(), omitted, "hash", body));
        return callId;
    }

    private ToolCall toolCall(String callId, boolean denied) {
        var digest = new ContentDigest(1, "ab");
        var call = denied
                ? ToolCall.denied(UUID.randomUUID(), id, 1, callId, "read", digest, "rule", NOW)
                : ToolCall.allowed(UUID.randomUUID(), id, 1, callId, "read", digest, NOW);
        tools.add(call);
        return call;
    }

    private StepContent step(RunTrace.Kind kind, Object stepId) {
        DomainQueryResponse<StepContent> response =
                handler().handle(new FindRunStepQuery(id, kind, stepId.toString()));
        return response.isSuccess() ? response.getResponse() : null;
    }

    private static String asking(String callId) {
        return "{\"turns\":[],\"answer\":{\"reasoning\":\"why\",\"text\":\"say\",\"toolCalls\":[{\"id\":\""
                + callId + "\",\"name\":\"read\",\"arguments\":{\"path\":\"a.txt\"}}]}}";
    }

    private static String answering(String callId) {
        return "{\"turns\":[{\"toolOutputs\":[{\"callId\":\"" + callId
                + "\",\"text\":\"found\",\"error\":true}]}],\"answer\":{\"toolCalls\":[]}}";
    }

    @Test
    void showsTheNewTurnsAndTheAnswerOfAModelCall() {
        var call = modelCall("{\"system\":\"sys\",\"turns\":[{\"user\":\"task\"}],\"answer\":{\"text\":\"ok\"}}", null);

        var content = step(RunTrace.Kind.MODEL, call);

        assertEquals("sys", content.system().text());
        assertEquals("task", content.turns().getFirst().text().text());
        assertEquals("ok", content.text().text());
        assertNull(content.missing());
    }

    @Test
    void findsArgumentsInTheAskingAnswerAndTheResultInTheNextCall() {
        modelCall(asking("t1"), null);
        // The turns are sent again after an answer that was cut off: the first result counts.
        modelCall(answering("t1"), null);
        modelCall(answering("t1"), null);
        var call = toolCall("t1", false);
        var denied = toolCall("t1", true);

        var content = step(RunTrace.Kind.TOOL, call.id());

        assertEquals("{\"path\":\"a.txt\"}", content.arguments().text());
        assertEquals("found", content.result().text().text());
        assertTrue(content.result().error());
        assertEquals("{\"path\":\"a.txt\"}", step(RunTrace.Kind.POLICY, denied.id()).arguments().text());
        // A step is found as the kind that it is.
        assertNull(step(RunTrace.Kind.TOOL, denied.id()));
    }

    @Test
    void cutsALongTextAndSaysHowLongItWas() {
        var long_ = "x".repeat(StepContent.Text.LIMIT + 5);
        var call = modelCall("{\"turns\":[{\"user\":\"" + long_ + "\"}],\"answer\":null}", null);

        var text = step(RunTrace.Kind.MODEL, call).turns().getFirst().text();

        assertEquals(StepContent.Text.LIMIT, text.text().length());
        assertEquals(StepContent.Text.LIMIT + 5, text.length());
        assertTrue(text.cut());
        assertFalse(StepContent.Text.of("short").cut());
    }

    @Test
    void saysWhyContentIsMissing() {
        modelCall(asking("t1"), null);
        var notSent = toolCall("t1", false);
        var withoutId = toolCall(null, false);
        assertEquals(StepContent.Reason.NOT_SENT, step(RunTrace.Kind.TOOL, notSent.id()).resultMissing().reason());
        assertEquals("{\"path\":\"a.txt\"}", step(RunTrace.Kind.TOOL, notSent.id()).arguments().text());
        assertEquals(StepContent.Reason.NOT_RECORDED, step(RunTrace.Kind.TOOL, withoutId.id()).missing().reason());

        var omitted = modelCall(null, "too large");
        assertEquals(StepContent.Reason.OMITTED, step(RunTrace.Kind.TOOL, notSent.id()).resultMissing().reason());
        assertEquals("too large", step(RunTrace.Kind.MODEL, omitted).missing().detail());

        entries.clear();
        assertEquals(StepContent.Reason.NOT_RECORDED, step(RunTrace.Kind.MODEL, omitted).missing().reason());

        ended = true;
        assertEquals(StepContent.Reason.EXPIRED, step(RunTrace.Kind.MODEL, omitted).missing().reason());
        assertEquals(StepContent.Reason.EXPIRED, step(RunTrace.Kind.TOOL, notSent.id()).missing().reason());
    }

    @Test
    void showsWhatTheRunProducedAndNothingOfAnotherRun() {
        var own = UUID.randomUUID();
        var other = UUID.randomUUID();
        artifacts.store(new NewArtifact(
                own, work, "implement", "report", "1.0.0", id, 1, Map.of(),
                "report".getBytes(StandardCharsets.UTF_8)));
        artifacts.store(new NewArtifact(
                other, work, "implement", "report", "1.0.0", new RunId(UUID.randomUUID()), 1, Map.of(),
                "no".getBytes(StandardCharsets.UTF_8)));

        assertEquals("report", step(RunTrace.Kind.ARTIFACT, own).artifact().text());
        assertNull(step(RunTrace.Kind.ARTIFACT, other));
        assertNull(step(RunTrace.Kind.MODEL, UUID.randomUUID()));
        assertNull(step(RunTrace.Kind.CONTEXT, "1"));
        assertNull(step(RunTrace.Kind.TOOL, "1:1"));
    }
}
