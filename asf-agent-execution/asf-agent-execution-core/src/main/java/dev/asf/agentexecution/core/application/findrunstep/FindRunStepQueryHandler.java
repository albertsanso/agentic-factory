package dev.asf.agentexecution.core.application.findrunstep;

import dev.asf.agentexecution.core.RunTrace;
import dev.asf.agentexecution.core.StepContent;
import dev.asf.agentexecution.core.StepContent.Missing;
import dev.asf.agentexecution.core.StepContent.Reason;
import dev.asf.agentexecution.core.StepContent.Text;
import dev.asf.agentexecution.core.Transcript;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.ToolCall;
import dev.asf.agentexecution.core.domain.model.ToolCallDecision;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.agentexecution.core.domain.port.RunTraceReader;
import dev.asf.agentexecution.core.domain.port.TranscriptRepository;
import dev.asf.knowledge.api.ArtifactStore;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Finds the content of a step. That of a tool call is only in the transcript of its attempt: its arguments in the answer
 * that asked for it, its result in the new turns of the next call. The ID that the model gave the call joins them.
 */
public class FindRunStepQueryHandler extends DomainQueryHandler<FindRunStepQuery, StepContent> {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final RunRepository runs;
    private final RunTraceReader records;
    private final TranscriptRepository transcripts;
    private final ArtifactStore artifacts;
    private final Clock clock;
    private final Duration retention;

    public FindRunStepQueryHandler(
            RunRepository runs,
            RunTraceReader records,
            TranscriptRepository transcripts,
            ArtifactStore artifacts,
            Clock clock,
            Duration retention) {
        this.runs = runs;
        this.records = records;
        this.transcripts = transcripts;
        this.artifacts = artifacts;
        this.clock = clock;
        this.retention = retention;
    }

    @Override
    public DomainQueryResponse<StepContent> handle(FindRunStepQuery query) {
        var run = runs.find(query.runId());
        var id = uuid(query.stepId());
        if (run.isEmpty() || id == null) {
            return DomainQueryResponse.failResponse(null);
        }
        var content = switch (query.kind()) {
            case MODEL -> model(run.get(), id);
            case TOOL, POLICY -> tool(run.get(), query.kind(), id);
            case ARTIFACT -> artifact(run.get(), id);
            case CONTEXT -> Optional.<StepContent>empty();
        };
        return content.map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }

    private static UUID uuid(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private boolean expired(Run run) {
        return transcripts.ended(run.task().workItemId(), clock.instant().minus(retention));
    }

    private Transcript transcript(Run run) {
        return transcripts.transcript(run.id(), clock.instant().minus(retention));
    }

    private Optional<StepContent> model(Run run, UUID id) {
        var call = records.read(run.id()).modelCalls().stream()
                .filter(one -> one.id().equals(id))
                .findFirst();
        if (call.isEmpty()) {
            return Optional.empty();
        }
        var step = new Builder(run, RunTrace.Kind.MODEL, id);
        if (expired(run)) {
            return Optional.of(step.missing(Missing.of(Reason.EXPIRED)).build());
        }
        var entry = transcript(run).attempts().stream()
                .flatMap(attempt -> attempt.entries().stream())
                .filter(one -> one.callId().equals(id))
                .findFirst();
        if (entry.isEmpty()) {
            return Optional.of(step.missing(Missing.of(Reason.NOT_RECORDED)).build());
        }
        if (entry.get().omitted() != null) {
            return Optional.of(step.missing(new Missing(Reason.OMITTED, entry.get().omitted())).build());
        }
        var body = JSON.readTree(entry.get().content());
        step.system = text(body.get("system"));
        step.turns = turns(body);
        var answer = body.get("answer");
        if (answer != null && !answer.isNull()) {
            step.reasoning = text(answer.get("reasoning"));
            step.text = text(answer.get("text"));
            var calls = new ArrayList<StepContent.Call>();
            for (var asked : list(answer.get("toolCalls"))) {
                calls.add(new StepContent.Call(
                        string(asked.get("id")), string(asked.get("name")), text(asked.get("arguments"))));
            }
            step.toolCalls = calls;
        }
        return Optional.of(step.build());
    }

    private Optional<StepContent> tool(Run run, RunTrace.Kind kind, UUID id) {
        var denied = kind == RunTrace.Kind.POLICY ? ToolCallDecision.DENIED : ToolCallDecision.ALLOWED;
        var found = records.read(run.id()).toolCalls().stream()
                .filter(one -> one.id().equals(id) && one.decision() == denied)
                .findFirst();
        if (found.isEmpty()) {
            return Optional.empty();
        }
        var step = new Builder(run, kind, id);
        if (expired(run)) {
            return Optional.of(step.missing(Missing.of(Reason.EXPIRED)).build());
        }
        content(step, found.get(), transcript(run));
        return Optional.of(step.build());
    }

    private static void content(Builder step, ToolCall call, Transcript transcript) {
        var entries = transcript.attempts().stream()
                .filter(attempt -> attempt.attempt() == call.attempt())
                .flatMap(attempt -> attempt.entries().stream())
                .toList();
        var bodies = entries.stream()
                .map(entry -> entry.content() == null ? null : JSON.readTree(entry.content()))
                .toList();
        int asking = -1;
        for (int i = 0; i < entries.size() && asking < 0 && call.callId() != null; i++) {
            var body = bodies.get(i);
            var answer = body == null ? null : body.get("answer");
            for (var asked : list(answer == null ? null : answer.get("toolCalls"))) {
                if (Objects.equals(string(asked.get("id")), call.callId())) {
                    step.arguments = text(asked.get("arguments"));
                    asking = i;
                }
            }
        }
        if (asking < 0) {
            step.missing = omitted(entries).orElse(Missing.of(Reason.NOT_RECORDED));
            return;
        }
        for (var body : bodies.subList(asking + 1, bodies.size())) {
            for (var turn : list(body == null ? null : body.get("turns"))) {
                for (var output : list(turn.get("toolOutputs"))) {
                    if (Objects.equals(string(output.get("callId")), call.callId())) {
                        step.result = new StepContent.Result(text(output.get("text")), flag(output.get("error")));
                        return;
                    }
                }
            }
        }
        var later = entries.subList(asking + 1, entries.size());
        step.resultMissing = later.isEmpty()
                ? Missing.of(Reason.NOT_SENT)
                : omitted(later).orElse(Missing.of(Reason.NOT_RECORDED));
    }

    private static Optional<Missing> omitted(List<Transcript.Entry> entries) {
        return entries.stream()
                .filter(entry -> entry.omitted() != null)
                .findFirst()
                .map(entry -> new Missing(Reason.OMITTED, entry.omitted()));
    }

    /** What the run produced; what a merge wrote with its name is not. */
    private Optional<StepContent> artifact(Run run, UUID id) {
        return artifacts.find(id)
                .filter(found -> run.id().equals(found.record().runId()) && found.record().attempt() > 0)
                .map(found -> {
                    var step = new Builder(run, RunTrace.Kind.ARTIFACT, id);
                    step.artifact = Text.of(new String(found.content(), StandardCharsets.UTF_8));
                    return step.build();
                });
    }

    private static List<StepContent.Turn> turns(JsonNode body) {
        var turns = new ArrayList<StepContent.Turn>();
        for (var turn : list(body.get("turns"))) {
            if (turn.has("user")) {
                turns.add(new StepContent.Turn("user", null, false, text(turn.get("user"))));
            }
            for (var output : list(turn.get("toolOutputs"))) {
                turns.add(new StepContent.Turn(
                        "toolOutput",
                        string(output.get("callId")),
                        flag(output.get("error")),
                        text(output.get("text"))));
            }
        }
        return turns;
    }

    private static Iterable<JsonNode> list(JsonNode node) {
        return node == null || !node.isArray() ? List.of() : node.values();
    }

    private static String string(JsonNode node) {
        return node == null || node.isNull() ? null : node.isString() ? node.stringValue() : node.toString();
    }

    private static boolean flag(JsonNode node) {
        return node != null && node.isBoolean() && node.booleanValue();
    }

    private static Text text(JsonNode node) {
        return Text.of(string(node));
    }

    private static final class Builder {

        private final Run run;
        private final RunTrace.Kind kind;
        private final UUID id;
        private Missing missing;
        private Missing resultMissing;
        private Text system;
        private List<StepContent.Turn> turns;
        private Text reasoning;
        private Text text;
        private List<StepContent.Call> toolCalls;
        private Text arguments;
        private StepContent.Result result;
        private Text artifact;

        private Builder(Run run, RunTrace.Kind kind, UUID id) {
            this.run = run;
            this.kind = kind;
            this.id = id;
        }

        private Builder missing(Missing why) {
            missing = why;
            return this;
        }

        private StepContent build() {
            return new StepContent(
                    run.id().value(), kind.name(), id.toString(), missing, resultMissing, system, turns, reasoning,
                    text, toolCalls, arguments, result, artifact);
        }
    }
}
