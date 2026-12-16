package dev.asf.toolgateway.runtime;

import dev.asf.agentexecution.api.RunGrant;
import dev.asf.platform.observability.Spans;
import dev.asf.platform.observability.Telemetry;
import dev.asf.toolgateway.core.domain.model.ToolDefinition;
import dev.asf.toolgateway.core.domain.model.ToolResult;
import dev.asf.toolgateway.core.domain.port.Tool;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/** A span for each call of a tool: its name and the sizes of what goes in and comes out. */
class TracedTool implements Tool {

    private static final JsonMapper JSON = new JsonMapper();

    private final Tool tool;
    private final Spans spans;

    TracedTool(Tool tool, Spans spans) {
        this.tool = tool;
        this.spans = spans;
    }

    @Override
    public ToolDefinition definition() {
        return tool.definition();
    }

    @Override
    public ToolResult call(RunGrant grant, Map<String, Object> arguments) {
        try (var span = spans.open(Telemetry.TOOL_CALL_SPAN)) {
            span.set(Telemetry.TOOL_NAME, tool.definition().name())
                    .set(Telemetry.ARGUMENTS_SIZE, (long) JSON.writeValueAsString(arguments).length());
            try {
                var result = tool.call(grant, arguments);
                span.set(Telemetry.RESULT_SIZE, (long) result.text().length())
                        .set(Telemetry.TOOL_ERROR, result.error());
                return result;
            } catch (RuntimeException e) {
                span.fail(e);
                throw e;
            }
        }
    }
}
