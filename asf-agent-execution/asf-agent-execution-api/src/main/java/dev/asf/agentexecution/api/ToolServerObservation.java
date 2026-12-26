package dev.asf.agentexecution.api;

import java.util.List;

/**
 * What one look at a server showed: the configured tools that it lists, or why it could not be listed. With a
 * {@code problem}, {@code tools} says nothing.
 */
public record ToolServerObservation(String server, List<ExternalToolDefinition> tools, String problem) {

    public ToolServerObservation {
        tools = tools == null ? List.of() : List.copyOf(tools);
    }

    public static ToolServerObservation of(String server, List<ExternalToolDefinition> tools) {
        return new ToolServerObservation(server, tools, null);
    }

    public static ToolServerObservation failed(String server, String problem) {
        return new ToolServerObservation(server, List.of(), problem);
    }
}
