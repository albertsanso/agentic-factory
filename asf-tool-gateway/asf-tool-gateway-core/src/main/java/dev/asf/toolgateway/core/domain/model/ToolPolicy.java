package dev.asf.toolgateway.core.domain.model;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * What each role may do: an allow-list of tools, the number of calls that an attempt may make, and rules on
 * arguments. A role may use a tool only if it is listed.
 */
public record ToolPolicy(
        Map<String, Set<String>> toolsByRole,
        Map<String, Integer> callLimits,
        Map<String, List<ArgumentRule>> rulesByRole) {

    /** The limit of a role that sets none. */
    public static final int DEFAULT_CALL_LIMIT = 500;

    public ToolPolicy {
        callLimits.forEach((role, limit) -> {
            if (limit < 1) {
                throw new IllegalArgumentException(
                        "The limit of calls of role '%s' must be above zero: %d".formatted(role, limit));
            }
        });
    }

    public ToolPolicy(Map<String, Set<String>> toolsByRole) {
        this(toolsByRole, Map.of(), Map.of());
    }

    public boolean allows(String role, String tool) {
        return toolsByRole.getOrDefault(role, Set.of()).contains(tool);
    }

    public int callLimit(String role) {
        return callLimits.getOrDefault(role, DEFAULT_CALL_LIMIT);
    }

    /** Why the role may not make this call, or empty if it may. */
    public Optional<String> denial(String role, String tool, Map<String, Object> arguments) {
        if (!allows(role, tool)) {
            return Optional.of("The tool '%s' is not available to you".formatted(tool));
        }
        return rulesByRole.getOrDefault(role, List.of()).stream()
                .filter(rule -> Objects.equals(rule.tool(), tool))
                .map(rule -> rule.denial(arguments))
                .flatMap(Optional::stream)
                .findFirst();
    }
}
