package dev.asf.workmanagement.core.domain.model;

import java.util.List;
import java.util.Objects;

/**
 * What a work item implements, for good: the slice {@code slice} of the version {@code version} of the requirement
 * {@code requirement} of its project, with the IDs of the criteria that it serves. {@code iteration} is the one that
 * started it, or null in continuous flow.
 */
public record RequirementLink(int requirement, int version, String slice, List<String> criteria, Integer iteration) {

    public RequirementLink {
        Objects.requireNonNull(slice, "slice must not be null");
        criteria = List.copyOf(criteria);
    }
}
