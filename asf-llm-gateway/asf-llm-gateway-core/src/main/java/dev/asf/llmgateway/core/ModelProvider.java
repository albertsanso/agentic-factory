package dev.asf.llmgateway.core;

import dev.asf.llmgateway.api.Completion;
import dev.asf.llmgateway.api.CompletionRequest;

/** Outbound port, implemented once per model vendor. */
public interface ModelProvider {

    Completion complete(ModelRoute route, CompletionRequest request);
}
