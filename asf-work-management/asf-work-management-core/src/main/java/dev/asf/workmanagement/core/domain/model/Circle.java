package dev.asf.workmanagement.core.domain.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Finds those that wait for each other, so that none of them could ever start. */
public final class Circle {

    private Circle() {}

    /** {@code waits} has what each one waits for. Answers with one circle in its order, or empty. */
    public static <T extends Comparable<T>> Optional<List<T>> in(Map<T, List<T>> waits) {
        var finished = new HashSet<T>();
        for (var start : waits.keySet().stream().sorted().toList()) {
            var circle = visit(start, waits, new ArrayList<>(), finished);
            if (circle.isPresent()) {
                return circle;
            }
        }
        return Optional.empty();
    }

    private static <T> Optional<List<T>> visit(T one, Map<T, List<T>> waits, List<T> path, Set<T> finished) {
        if (path.contains(one)) {
            return Optional.of(List.copyOf(path.subList(path.indexOf(one), path.size())));
        }
        if (finished.contains(one)) {
            return Optional.empty();
        }
        path.add(one);
        for (var next : waits.getOrDefault(one, List.of())) {
            var circle = visit(next, waits, path, finished);
            if (circle.isPresent()) {
                return circle;
            }
        }
        path.removeLast();
        finished.add(one);
        return Optional.empty();
    }
}
