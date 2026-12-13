package dev.asf.llmgateway.api;

import java.util.List;

/**
 * {@code turn} is the whole answer in the provider's own format, to be sent back as {@link Turn#assistant}.
 * {@code model} is the one that answered, which can differ from the one the gateway tried first.
 */
public record Completion(
        String text,
        List<ToolCall> toolCalls,
        String turn,
        Outcome outcome,
        String model,
        long inputTokens,
        long outputTokens) {

    public enum Outcome {
        COMPLETED,
        /** The model waits for the outputs of {@code toolCalls}. */
        TOOL_CALLS,
        /** Nothing in the answer can be relied on, and {@code turn} must not be sent back. */
        TRUNCATED,
        REFUSED
    }
}
