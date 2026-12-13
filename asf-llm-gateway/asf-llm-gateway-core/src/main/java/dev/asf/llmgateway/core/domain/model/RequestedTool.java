package dev.asf.llmgateway.core.domain.model;

import java.util.Map;

/** The arguments come from the model and may not follow the schema of the tool. */
public record RequestedTool(String id, String name, Map<String, Object> arguments) {}
