package dev.asf.llmgateway.core.model;

import java.util.Map;

/** {@code inputSchema} is a JSON schema. */
public record OfferedTool(String name, String description, Map<String, Object> inputSchema) {}
