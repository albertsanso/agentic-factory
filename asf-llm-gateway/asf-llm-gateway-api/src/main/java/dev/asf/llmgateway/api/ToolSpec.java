package dev.asf.llmgateway.api;

import java.util.Map;

/** {@code inputSchema} is a JSON schema. */
public record ToolSpec(String name, String description, Map<String, Object> inputSchema) {}
