package dev.asf.llmgateway.core;


/** Outbound port, implemented once per model vendor. */
public interface ModelProvider {

    ModelAnswer complete(ModelRoute route, ModelRequest request);
}
