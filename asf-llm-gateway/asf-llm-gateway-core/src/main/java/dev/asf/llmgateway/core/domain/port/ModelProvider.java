package dev.asf.llmgateway.core.domain.port;

import dev.asf.llmgateway.core.domain.model.ModelAnswer;
import dev.asf.llmgateway.core.domain.model.ModelRequest;
import dev.asf.llmgateway.core.domain.model.ModelRoute;

/** Outbound port, implemented once per model vendor. */
public interface ModelProvider {

    ModelAnswer complete(ModelRoute route, ModelRequest request);
}
