package dev.asf.toolgateway.core.domain.model;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Denies a call of {@code tool} whose {@code argument} matches one of the patterns. A value is matched as given
 * and, read as a path, also in its form relative to the root of the repository with {@code .} and {@code ..}
 * resolved.
 */
public record ArgumentRule(String tool, String argument, List<GlobPattern> deny) {

    /** Where the checkout is in a sandbox. */
    private static final String ROOT = "/workspace/repo";

    public ArgumentRule {
        Objects.requireNonNull(tool, "tool must not be null");
        Objects.requireNonNull(argument, "argument must not be null");
        deny = List.copyOf(deny);
        if (deny.isEmpty()) {
            throw new IllegalArgumentException("A rule needs at least one pattern");
        }
    }

    /** The reason, which names the rule and never the value, or empty if the rule does not deny the call. */
    public Optional<String> denial(Map<String, Object> arguments) {
        var value = arguments.get(argument);
        if (value == null) {
            return Optional.empty();
        }
        var given = value.toString();
        var path = relativePath(given);
        return deny.stream()
                .filter(pattern -> pattern.matches(given) || path.map(pattern::matches).orElse(false))
                .findFirst()
                .map(pattern -> "Denied by the rule on the argument '%s' of %s: it must not match '%s'"
                        .formatted(argument, tool, pattern.text()));
    }

    /** Empty if the value, read as a path, leads out of the repository. */
    private static Optional<String> relativePath(String value) {
        var names = new ArrayDeque<String>();
        for (var name : (value.startsWith("/") ? value : ROOT + "/" + value).split("/")) {
            if (name.equals("..")) {
                names.pollLast();
            } else if (!name.isEmpty() && !name.equals(".")) {
                names.addLast(name);
            }
        }
        var path = "/" + String.join("/", names);
        return path.startsWith(ROOT + "/") ? Optional.of(path.substring(ROOT.length() + 1)) : Optional.empty();
    }
}
