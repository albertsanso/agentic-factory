package dev.asf.workmanagement.core.domain.model;

import dev.asf.workmanagement.core.PlanningRefusedException;
import java.util.List;

/**
 * One future work item of a requirement: what to do, the criteria that it serves, and the slices of the same
 * requirement that it waits for.
 */
public record Slice(String id, String title, String text, List<String> criteria, List<String> dependsOn) {

    /** The only slice of a requirement that nobody has split. */
    public static final String WHOLE = "S1";

    private static final int MAX_TEXT = 10_000;

    public Slice {
        id = id == null ? "" : id.strip();
        if (!AcceptanceCriterion.isId(id)) {
            throw PlanningRefusedException.invalid(
                    "'%s' is not the ID of a work item: use a letter, then letters, digits, dots and hyphens, at most 20"
                            .formatted(id),
                    id);
        }
        title = RequirementVersion.title(title, "The work item " + id, id);
        text = text == null ? "" : text.strip();
        if (text.length() > MAX_TEXT) {
            throw PlanningRefusedException.invalid(
                    "The text of the work item %s has more than %d characters".formatted(id, MAX_TEXT), id);
        }
        criteria = distinct(criteria);
        dependsOn = distinct(dependsOn);
    }

    private static List<String> distinct(List<String> ids) {
        return ids == null ? List.of() : ids.stream().map(String::strip).distinct().toList();
    }
}
