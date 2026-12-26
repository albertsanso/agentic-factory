package dev.asf.toolgateway.core.domain.model;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Denies a call of {@code tool} whose {@code argument} matches one of the patterns. A value is matched as given
 * and, read as a path, also in its form relative to the root of the repository with {@code .} and {@code ..}
 * resolved. In a list or an object, every value within it is matched so.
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
        return values(arguments.get(argument))
                .map(this::matching)
                .flatMap(Optional::stream)
                .findFirst()
                .map(pattern -> "Denied by the rule on the argument '%s' of %s: it must not match '%s'"
                        .formatted(argument, tool, pattern.text()));
    }

    /** The value as text, or every value within it if it is a list or an object. */
    private static Stream<String> values(Object value) {
        return switch (value) {
            case null -> Stream.empty();
            case Map<?, ?> map -> map.values().stream().flatMap(ArgumentRule::values);
            case Collection<?> list -> list.stream().flatMap(ArgumentRule::values);
            default -> Stream.of(value.toString());
        };
    }

    private Optional<GlobPattern> matching(String given) {
        var path = relativePath(given);
        return deny.stream()
                .filter(pattern -> pattern.matches(given) || path.map(pattern::matches).orElse(false))
                .findFirst();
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
