package dev.asf.toolgateway.runtime;

import dev.asf.toolgateway.core.domain.model.ArgumentRule;
import dev.asf.toolgateway.core.domain.model.GlobPattern;
import dev.asf.toolgateway.core.domain.model.ToolPolicy;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.Yaml;

/**
 * Reads {@code <role>/tools.yaml} for every role. A role without the file gets no tools. A file with a key it
 * does not know, or a part that is not of the expected form, stops the start, so that no rule is lost silently.
 */
final class ToolPolicyFiles {

    private ToolPolicyFiles() {}

    static ToolPolicy read(Path directory) throws IOException {
        var toolsByRole = new HashMap<String, Set<String>>();
        var limits = new HashMap<String, Integer>();
        var rules = new HashMap<String, List<ArgumentRule>>();
        try (var roles = Files.newDirectoryStream(directory, Files::isDirectory)) {
            for (var role : roles) {
                var file = role.resolve("tools.yaml");
                if (Files.exists(file)) {
                    var name = role.getFileName().toString();
                    try {
                        var content = map(new Yaml().load(Files.readString(file)), "tools", "limits", "rules");
                        toolsByRole.put(name, Set.copyOf(strings(content.get("tools"))));
                        if (content.containsKey("limits")) {
                            limits.put(name, calls(content.get("limits")));
                        }
                        if (content.containsKey("rules")) {
                            rules.put(name, list(content.get("rules")).stream().map(ToolPolicyFiles::rule).toList());
                        }
                    } catch (IllegalArgumentException e) {
                        throw new IllegalArgumentException("%s: %s".formatted(file, e.getMessage()), e);
                    }
                }
            }
        }
        return new ToolPolicy(toolsByRole, limits, rules);
    }

    private static int calls(Object limits) {
        if (map(limits, "calls").get("calls") instanceof Integer calls && calls > 0) {
            return calls;
        }
        throw new IllegalArgumentException("limits.calls must be a number above zero");
    }

    private static ArgumentRule rule(Object value) {
        var rule = map(value, "tool", "argument", "deny");
        if (rule.get("tool") instanceof String tool && rule.get("argument") instanceof String argument) {
            return new ArgumentRule(
                    tool, argument, strings(rule.get("deny")).stream().map(GlobPattern::new).toList());
        }
        throw new IllegalArgumentException("A rule needs 'tool', 'argument' and 'deny'");
    }

    private static Map<?, ?> map(Object value, String... keys) {
        if (value instanceof Map<?, ?> map) {
            map.keySet().forEach(key -> {
                if (!List.of(keys).contains(key)) {
                    throw new IllegalArgumentException("Unknown key '%s'".formatted(key));
                }
            });
            return map;
        }
        throw new IllegalArgumentException("Expected the keys " + String.join(", ", keys));
    }

    private static List<?> list(Object value) {
        if (value instanceof List<?> list) {
            return list;
        }
        throw new IllegalArgumentException("Expected a list, not " + value);
    }

    private static List<String> strings(Object value) {
        return list(value).stream()
                .map(entry -> {
                    if (entry instanceof String text) {
                        return text;
                    }
                    throw new IllegalArgumentException("Expected a text, not " + entry);
                })
                .toList();
    }
}
