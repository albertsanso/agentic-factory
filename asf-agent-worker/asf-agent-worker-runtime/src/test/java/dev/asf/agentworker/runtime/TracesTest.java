package dev.asf.agentworker.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentworker.core.Agent;
import dev.asf.agentworker.core.domain.model.AgentLimits;
import dev.asf.agentworker.core.domain.port.Toolbox;
import dev.asf.llmgateway.api.Completion;
import dev.asf.llmgateway.api.ToolCall;
import dev.asf.llmgateway.api.ToolOutput;
import dev.asf.llmgateway.api.ToolSpec;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.observability.RunTrace;
import dev.asf.platform.observability.Spans;
import dev.asf.platform.observability.Telemetry;
import io.micrometer.observation.ObservationRegistry;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TracesTest {

    private final InMemorySpanExporter exporter = InMemorySpanExporter.create();
    private final Spans spans = new Spans(
            OpenTelemetrySdk.builder()
                    .setTracerProvider(SdkTracerProvider.builder()
                            .addSpanProcessor(SimpleSpanProcessor.create(exporter))
                            .build())
                    .build(),
            ObservationRegistry.create());

    @Test
    void theAgentLoopAndItsCallsAreInTheAttemptOfTheRunAndHoldNoContent() throws InterruptedException {
        var answers = new ArrayDeque<>(List.of(
                new Completion(
                        "secret-answer",
                        List.of(
                                new ToolCall("1", "read_file", Map.of("path", "secret-argument")),
                                new ToolCall("2", "secret-name", Map.of())),
                        "secret-turn",
                        Completion.Outcome.TOOL_CALLS,
                        "claude-test",
                        12,
                        34),
                new Completion(
                        """
                        {"outcome": "done", "summary": "secret-summary", "output": "secret-output",\
                         "risk_tier": "none", "risk_reason": ""}""",
                        List.of(),
                        "secret-turn",
                        Completion.Outcome.COMPLETED,
                        "claude-test",
                        56,
                        78)));
        Toolbox toolbox = _ -> new Toolbox.Session() {
            @Override
            public List<ToolSpec> tools() {
                return List.of(new ToolSpec("read_file", "Reads", Map.of("type", "object")));
            }

            @Override
            public Optional<String> contextPack(String task) {
                return Optional.empty();
            }

            @Override
            public ToolOutput call(ToolCall call) {
                return new ToolOutput(call.id(), "secret-content", false);
            }

            @Override
            public void close() {}
        };
        var agent = new Agent(
                new TracedLlmApi(_ -> answers.remove(), spans),
                new TracedToolbox(toolbox, spans),
                new AgentLimits(4, 1, Duration.ofMillis(1)));
        var run = new ClaimedRun(
                new RunId(UUID.randomUUID()),
                2,
                "secret-token",
                new AgentTask(new WorkItemId(UUID.randomUUID()), "implement", "coder", "demo", "secret-prompt", "secret-system"),
                List.of(),
                Duration.ofMinutes(1));

        agent.perform(run);

        var finished = exporter.getFinishedSpanItems();
        assertThat(finished).extracting(SpanData::getName)
                .containsExactly("model call", "tool call", "tool call", "model call", "agent loop");
        var loop = finished.getLast();
        assertThat(loop.getParentSpanId()).isEqualTo(RunTrace.attemptSpanId(run.runId(), 2));
        assertThat(finished).allSatisfy(span -> {
            assertThat(span.getTraceId()).isEqualTo(RunTrace.traceId(run.runId()));
            if (span != loop) {
                assertThat(span.getParentSpanId()).isEqualTo(loop.getSpanId());
            }
        });
        assertThat(finished.getFirst().getAttributes().get(Telemetry.MODEL)).isEqualTo("claude-test");
        assertThat(finished.getFirst().getAttributes().get(Telemetry.INPUT_TOKENS)).isEqualTo(12);
        assertThat(finished.get(1).getAttributes().get(Telemetry.TOOL_NAME)).isEqualTo("read_file");
        assertThat(finished.get(1).getAttributes().get(Telemetry.RESULT_SIZE)).isEqualTo("secret-content".length());
        assertThat(finished.get(2).getAttributes().get(Telemetry.TOOL_NAME)).isEqualTo("unknown");
        assertThat(finished.toString()).doesNotContain("secret");
    }
}
