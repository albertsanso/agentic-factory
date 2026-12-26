package dev.asf.agentexecution.core.domain.model;

import dev.asf.platform.kernel.ToolDigest;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;

/**
 * What a server said about one of its tools, known by its digest: what agents are given of it and what an approval
 * rests on. {@code readOnlyHint} is null if the server does not say.
 */
public record ToolDefinitionContent(
        String digest, String name, String description, Map<String, Object> inputSchema, Boolean readOnlyHint) {

    public ToolDefinitionContent {
        Objects.requireNonNull(digest, "digest must not be null");
        Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(description, "description must not be null");
        Objects.requireNonNull(inputSchema, "inputSchema must not be null");
    }

    public static ToolDefinitionContent of(
            String name, String description, Map<String, Object> inputSchema, Boolean readOnlyHint) {
        var text = description == null ? "" : description;
        var schema = inputSchema == null ? Map.<String, Object>of() : inputSchema;
        return new ToolDefinitionContent(
                ToolDigest.of(name, text, schema, readOnlyHint), name, text, schema, readOnlyHint);
    }

    /** The bytes that the digest is made of. */
    public byte[] content() {
        return ToolDigest.content(name, description, inputSchema, readOnlyHint).getBytes(StandardCharsets.UTF_8);
    }
}
