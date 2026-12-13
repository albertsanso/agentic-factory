package dev.asf.toolgateway.core.domain.model;

/** An error is feedback for the agent, which can correct itself and try again. */
public record ToolResult(String text, boolean error) {

    public static ToolResult ok(String text) {
        return new ToolResult(text, false);
    }

    public static ToolResult error(String text) {
        return new ToolResult(text, true);
    }
}
