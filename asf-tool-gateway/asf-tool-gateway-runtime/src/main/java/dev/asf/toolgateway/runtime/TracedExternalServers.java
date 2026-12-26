package dev.asf.toolgateway.runtime;

import dev.asf.platform.observability.Spans;
import dev.asf.platform.observability.Telemetry;
import dev.asf.toolgateway.core.ExternalServerException;
import dev.asf.toolgateway.core.domain.model.ExternalDefinition;
import dev.asf.toolgateway.core.domain.model.ToolResult;
import dev.asf.toolgateway.core.domain.port.ExternalServers;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/** A span for each call of an external tool, as for the others: its name and sizes, never content. */
class TracedExternalServers implements ExternalServers {

    private static final JsonMapper JSON = new JsonMapper();

    private final ExternalServers servers;
    private final Spans spans;

    TracedExternalServers(ExternalServers servers, Spans spans) {
        this.servers = servers;
        this.spans = spans;
    }

    @Override
    public List<ExternalDefinition> list(String server) throws ExternalServerException {
        return servers.list(server);
    }

    @Override
    public ToolResult call(String server, String tool, Map<String, Object> arguments) {
        try (var span = spans.open(Telemetry.TOOL_CALL_SPAN)) {
            span.set(Telemetry.TOOL_NAME, server + "__" + tool)
                    .set(Telemetry.ARGUMENTS_SIZE, (long) JSON.writeValueAsString(arguments).length());
            var result = servers.call(server, tool, arguments);
            span.set(Telemetry.RESULT_SIZE, (long) result.text().length()).set(Telemetry.TOOL_ERROR, result.error());
            return result;
        }
    }
}
