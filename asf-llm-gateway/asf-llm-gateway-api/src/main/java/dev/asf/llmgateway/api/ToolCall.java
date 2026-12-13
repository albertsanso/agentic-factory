package dev.asf.llmgateway.api;

import java.util.Map;

/** The arguments come from the model and may not follow the schema of the tool. */
public record ToolCall(String id, String name, Map<String, Object> arguments) {}
