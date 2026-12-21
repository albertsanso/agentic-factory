package dev.asf.llmgateway.core.domain.model;

/**
 * {@code compactAtTokens} is the size of a conversation, in input tokens, at which the model writes a summary of it
 * in place of an answer; null if this call must not be answered with a summary.
 */
public record ModelRoute(String model, String effort, int maxOutputTokens, Integer compactAtTokens) {

    public ModelRoute(String model, String effort, int maxOutputTokens) {
        this(model, effort, maxOutputTokens, null);
    }
}
