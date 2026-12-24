package dev.asf.workmanagement.core.domain.model;

import dev.asf.workmanagement.core.PlanningRefusedException;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** The work items that a version of a requirement becomes. {@code author} is a person, or null if an agent made it. */
public record Split(String author, List<Slice> slices) {

    public static final int MAX_SLICES = 10;

    public Split {
        slices = List.copyOf(slices);
    }

    public boolean byAgent() {
        return author == null;
    }

    /**
     * Refuses a split that cannot be carried out.
     *
     * @param known the IDs of all criteria of the version
     * @param open those that some slice must serve, as nothing covers them yet
     */
    static void check(List<Slice> slices, Collection<String> known, Collection<String> open) {
        if (slices.isEmpty() || slices.size() > MAX_SLICES) {
            throw PlanningRefusedException.invalid(
                    "A requirement is split into 1 to %d work items, not %d".formatted(MAX_SLICES, slices.size()), null);
        }
        var ids = new HashSet<String>();
        for (var slice : slices) {
            if (!ids.add(slice.id())) {
                throw PlanningRefusedException.invalid("Two work items have the ID " + slice.id(), slice.id());
            }
        }
        var served = new HashSet<String>();
        Map<String, List<String>> waits = new HashMap<>();
        for (var slice : slices) {
            for (var criterion : slice.criteria()) {
                if (!known.contains(criterion)) {
                    throw PlanningRefusedException.invalid(
                            "The work item %s serves the unknown criterion %s".formatted(slice.id(), criterion),
                            criterion);
                }
                served.add(criterion);
            }
            if (slice.criteria().isEmpty()) {
                throw PlanningRefusedException.invalid(
                        "The work item %s serves no criterion".formatted(slice.id()), slice.id());
            }
            for (var other : slice.dependsOn()) {
                if (!ids.contains(other)) {
                    throw PlanningRefusedException.invalid(
                            "The work item %s waits for the unknown %s".formatted(slice.id(), other), slice.id());
                }
            }
            waits.put(slice.id(), slice.dependsOn());
        }
        for (var criterion : open) {
            if (!served.contains(criterion)) {
                throw PlanningRefusedException.invalid(
                        "No work item serves the criterion " + criterion, criterion);
            }
        }
        Circle.in(waits).ifPresent(circle -> {
            throw PlanningRefusedException.invalid(
                    "These work items wait for each other: " + String.join(", ", circle), circle.getFirst());
        });
    }
}
