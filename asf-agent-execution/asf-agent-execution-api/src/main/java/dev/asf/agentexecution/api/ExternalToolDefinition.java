package dev.asf.agentexecution.api;

import java.util.Map;

/**
 * A tool as its server describes it, under the name that the server has for it. {@code readOnlyHint} is null if the
 * server does not say.
 */
public record ExternalToolDefinition(
        String name, String description, Map<String, Object> inputSchema, Boolean readOnlyHint) {}
