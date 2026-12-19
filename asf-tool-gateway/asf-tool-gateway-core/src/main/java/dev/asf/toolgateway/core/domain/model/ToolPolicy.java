package dev.asf.toolgateway.core.domain.model;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * What one run may do, as the version of its agent says: an allow-list of tools, the number of calls that an
 * attempt may make, and rules on arguments. A tool may be used only if it is listed.
 */
public record ToolPolicy(Set<String> tools, int callLimit, List<ArgumentRule> rules) {

    public ToolPolicy {
        tools = Set.copyOf(tools);
        rules = List.copyOf(rules);
        if (callLimit < 1) {
            throw new IllegalArgumentException("The limit of calls must be above zero: " + callLimit);
        }
    }

    public boolean allows(String tool) {
        return tools.contains(tool);
    }

    /** Why the call may not be made, or empty if it may. */
    public Optional<String> denial(String tool, Map<String, Object> arguments) {
        if (!allows(tool)) {
            return Optional.of("The tool '%s' is not available to you".formatted(tool));
        }
        return rules.stream()
                .filter(rule -> Objects.equals(rule.tool(), tool))
                .map(rule -> rule.denial(arguments))
                .flatMap(Optional::stream)
                .findFirst();
    }
}
