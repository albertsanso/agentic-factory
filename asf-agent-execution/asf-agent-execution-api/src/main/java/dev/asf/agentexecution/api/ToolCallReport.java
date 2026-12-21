package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import java.util.List;
import java.util.UUID;

/**
 * How an admitted call ended. {@code resultSize} is in bytes and {@code resultSha256} in hex; they and
 * {@code result} are null if the tool broke. {@code result} is kept only to answer a repeat of the call.
 * {@code egress} holds the requests that left the sandbox through its proxy while the tool ran.
 */
public record ToolCallReport(
        UUID toolCallId,
        RunId runId,
        int attempt,
        Outcome outcome,
        long durationMillis,
        Long resultSize,
        String resultSha256,
        String result,
        List<EgressRequestReport> egress) {

    public ToolCallReport {
        egress = egress == null ? List.of() : List.copyOf(egress);
    }

    public enum Outcome {
        OK,
        /** The tool answered with an error. */
        ERROR,
        /** The tool failed without an answer. */
        BROKE
    }
}
