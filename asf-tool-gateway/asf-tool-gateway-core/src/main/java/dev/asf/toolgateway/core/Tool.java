package dev.asf.toolgateway.core;

import dev.asf.agentexecution.api.RunGrant;
import dev.asf.toolgateway.core.model.ToolDefinition;
import dev.asf.toolgateway.core.model.ToolResult;
import java.util.Map;

public interface Tool {

    ToolDefinition definition();

    /** Throws an exception only when the run cannot continue, for example because its sandbox is gone. */
    ToolResult call(RunGrant grant, Map<String, Object> arguments);
}
