package dev.asf.toolgateway.core.domain.model;

import dev.asf.platform.kernel.ToolDigest;
import java.util.Map;

/**
 * A tool as an external server describes it now, under the name that the server has for it. {@code readOnlyHint} is
 * null if the server does not say.
 */
public record ExternalDefinition(
        String name, String description, Map<String, Object> inputSchema, Boolean readOnlyHint) {

    public String digest() {
        return ToolDigest.of(name, description, inputSchema, readOnlyHint);
    }
}
