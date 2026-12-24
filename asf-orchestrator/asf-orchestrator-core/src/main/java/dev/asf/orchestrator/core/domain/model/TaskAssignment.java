package dev.asf.orchestrator.core.domain.model;

import java.util.List;

/**
 * The one task of a plan that a run works on. {@code others} are the other tasks of the plan, in its order. {@code
 * conflictFiles} are those that the run finds in conflict and has to resolve, or none if it does the task itself; the
 * other side of the conflict is that of {@code conflictsWith}.
 */
public record TaskAssignment(
        String id,
        String title,
        String description,
        List<IntentSpecification.Criterion> criteria,
        List<String> areas,
        List<Other> others,
        List<String> conflictFiles,
        List<Other> conflictsWith) {

    public TaskAssignment {
        criteria = List.copyOf(criteria);
        areas = List.copyOf(areas);
        others = List.copyOf(others);
        conflictFiles = List.copyOf(conflictFiles);
        conflictsWith = List.copyOf(conflictsWith);
    }

    public record Other(String id, String title, Place place) {}

    /** Where the changes of another task are. */
    public enum Place {
        IN_SANDBOX,
        BEING_DONE,
        LATER
    }
}
