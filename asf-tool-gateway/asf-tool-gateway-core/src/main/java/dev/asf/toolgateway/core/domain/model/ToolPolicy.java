package dev.asf.toolgateway.core.domain.model;

import java.util.Map;
import java.util.Set;

/** Allow-list: a role may use a tool only if it is listed. */
public record ToolPolicy(Map<String, Set<String>> toolsByRole) {

    public boolean allows(String role, String tool) {
        return toolsByRole.getOrDefault(role, Set.of()).contains(tool);
    }
}
