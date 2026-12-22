package dev.asf.agentworker.runtime;

import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentworker.core.domain.port.Toolbox;
import dev.asf.llmgateway.api.ToolCall;
import dev.asf.llmgateway.api.ToolOutput;
import dev.asf.llmgateway.api.ToolSpec;
import dev.asf.platform.observability.OpenSpan;
import dev.asf.platform.observability.RunIdentity;
import dev.asf.platform.observability.Spans;
import dev.asf.platform.observability.Telemetry;
import java.util.List;
import java.util.Optional;
import tools.jackson.databind.json.JsonMapper;

/**
 * The span of the agent loop, from the opening of its tools to their closing, which the agent does on one
 * thread, and a span for each tool call. Neither holds what was passed to a tool or came back.
 */
class TracedToolbox implements Toolbox {

    private final Toolbox toolbox;
    private final Spans spans;
    private final JsonMapper json = new JsonMapper();

    TracedToolbox(Toolbox toolbox, Spans spans) {
        this.toolbox = toolbox;
        this.spans = spans;
    }

    @Override
    public Session open(ClaimedRun run) {
        var task = run.task();
        var identity = new RunIdentity(task.workItemId().value().toString(), task.stage(), task.agentRole());
        var loop = spans.openInAttempt(Telemetry.AGENT_SPAN, run.runId(), run.attempt(), identity);
        try {
            return new TracedSession(toolbox.open(run), loop);
        } catch (RuntimeException e) {
            loop.fail(e);
            loop.close();
            throw e;
        }
    }

    private class TracedSession implements Session {

        private final Session session;
        private final OpenSpan loop;

        TracedSession(Session session, OpenSpan loop) {
            this.session = session;
            this.loop = loop;
        }

        @Override
        public List<ToolSpec> tools() {
            return session.tools();
        }

        @Override
        public Optional<String> contextPack(String task) {
            return session.contextPack(task);
        }

        @Override
        public ToolOutput call(ToolCall call) {
            // The model chooses the name, so one that no tool has could hold anything.
            var name = session.tools().stream().anyMatch(tool -> tool.name().equals(call.name()))
                    ? call.name()
                    : "unknown";
            try (var span = spans.open(Telemetry.TOOL_CALL_SPAN)) {
                span.set(Telemetry.TOOL_NAME, name)
                        .set(Telemetry.ARGUMENTS_SIZE, (long) json.writeValueAsString(call.arguments()).length());
                try {
                    var output = session.call(call);
                    span.set(Telemetry.RESULT_SIZE, (long) output.text().length())
                            .set(Telemetry.TOOL_ERROR, output.error());
                    return output;
                } catch (RuntimeException e) {
                    span.fail(e);
                    throw e;
                }
            }
        }

        @Override
        public void close() {
            try {
                session.close();
            } finally {
                loop.close();
            }
        }
    }
}
