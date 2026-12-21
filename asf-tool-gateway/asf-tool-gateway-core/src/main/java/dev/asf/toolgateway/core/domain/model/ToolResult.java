package dev.asf.toolgateway.core.domain.model;

import dev.asf.agentexecution.api.EgressRequestReport;
import java.util.List;

/**
 * An error is feedback for the agent, which can correct itself and try again. {@code egress} holds the requests
 * that left the sandbox while the tool ran; the agent never sees them, the ledger records them.
 */
public record ToolResult(String text, boolean error, List<EgressRequestReport> egress) {

    public ToolResult {
        egress = egress == null ? List.of() : List.copyOf(egress);
    }

    public ToolResult(String text, boolean error) {
        this(text, error, List.of());
    }

    public static ToolResult ok(String text) {
        return new ToolResult(text, false);
    }

    public static ToolResult error(String text) {
        return new ToolResult(text, true);
    }

    public ToolResult withEgress(List<EgressRequestReport> egress) {
        return new ToolResult(text, error, egress);
    }
}
