package dev.asf.llmgateway.core.domain.model;

import java.util.List;

/**
 * {@code turn} is the whole answer in the provider's own format, to be sent back as {@link Message#assistant}.
 * {@code model} is the one that answered, which can differ from the one the gateway tried first.
 * {@code inputTokens} and {@code outputTokens} are what that answer used, {@code usages} what every attempt of
 * the call used. {@code reasoning} is the summary of its reasoning that the model gave, or null.
 */
public record ModelAnswer(
        String text,
        List<RequestedTool> toolCalls,
        String turn,
        Outcome outcome,
        String model,
        long inputTokens,
        long outputTokens,
        List<TokenUsage> usages,
        String reasoning) {

    public ModelAnswer(
            String text,
            List<RequestedTool> toolCalls,
            String turn,
            Outcome outcome,
            String model,
            long inputTokens,
            long outputTokens,
            List<TokenUsage> usages) {
        this(text, toolCalls, turn, outcome, model, inputTokens, outputTokens, usages, null);
    }

    public enum Outcome {
        COMPLETED,
        /** The model waits for the outputs of {@code toolCalls}. */
        TOOL_CALLS,
        /** Nothing in the answer can be relied on, and {@code turn} must not be sent back. */
        TRUNCATED,
        REFUSED,
        /** {@code turn} is a summary of the conversation, which takes the place of all turns before it. */
        COMPACTED,
        /** A summary was tried and failed; {@code turn} must not be sent back. */
        NOT_COMPACTED
    }
}
