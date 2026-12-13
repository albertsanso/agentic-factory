package dev.asf.llmgateway.core;

import dev.asf.llmgateway.api.Completion;
import dev.asf.llmgateway.api.CompletionRequest;
import dev.asf.llmgateway.api.LlmApi;

/** Chooses the model for each request. All requests share one route until routing by role is added. */
public class LlmGateway implements LlmApi {

    private final ModelProvider provider;
    private final ModelRoute route;

    public LlmGateway(ModelProvider provider, ModelRoute route) {
        this.provider = provider;
        this.route = route;
    }

    @Override
    public Completion complete(CompletionRequest request) {
        return provider.complete(route, request);
    }
}
