package dev.asf.llmgateway.core;

import dev.asf.llmgateway.core.model.ModelAnswer;
import dev.asf.llmgateway.core.model.ModelRequest;
import dev.asf.llmgateway.core.model.ModelRoute;

/** Outbound port, implemented once per model vendor. */
public interface ModelProvider {

    ModelAnswer complete(ModelRoute route, ModelRequest request);
}
