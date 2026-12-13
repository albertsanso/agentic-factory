package dev.asf.llmgateway.api;

public interface LlmApi {

    /** @throws LlmException if no model produced an answer */
    Completion complete(CompletionRequest request);
}
