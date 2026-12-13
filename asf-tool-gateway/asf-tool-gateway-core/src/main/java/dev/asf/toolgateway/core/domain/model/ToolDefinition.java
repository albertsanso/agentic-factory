package dev.asf.toolgateway.core.domain.model;

import java.util.Map;

/** {@code inputSchema} is a JSON schema; arguments are validated against it before the tool is called. */
public record ToolDefinition(String name, String description, Map<String, Object> inputSchema) {}
