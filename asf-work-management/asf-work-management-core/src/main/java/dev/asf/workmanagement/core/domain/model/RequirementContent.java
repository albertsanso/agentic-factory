package dev.asf.workmanagement.core.domain.model;

import dev.asf.workmanagement.core.PlanningRefusedException;
import java.util.HashSet;
import java.util.List;

/**
 * What belongs to a version of a requirement: another content is another version. {@code repository} is null while
 * nobody has named it, and {@code dependsOn} has the numbers of requirements of the same project.
 */
public record RequirementContent(
        String title, String description, String repository, List<Integer> dependsOn, List<AcceptanceCriterion> criteria) {

    private static final int MAX_DESCRIPTION = 20_000;
    private static final int MAX_CRITERIA = 50;

    public RequirementContent {
        title = RequirementVersion.title(title, "A requirement", "title");
        description = description == null ? "" : description.strip();
        if (description.length() > MAX_DESCRIPTION) {
            throw PlanningRefusedException.invalid(
                    "The description has more than %d characters".formatted(MAX_DESCRIPTION), "description");
        }
        repository = repository == null || repository.isBlank() ? null : repository.strip();
        dependsOn = dependsOn == null ? List.of() : dependsOn.stream().distinct().sorted().toList();
        criteria = criteria == null ? List.of() : List.copyOf(criteria);
        if (criteria.size() > MAX_CRITERIA) {
            throw PlanningRefusedException.invalid(
                    "A requirement has at most %d criteria".formatted(MAX_CRITERIA), "criteria");
        }
        var ids = new HashSet<String>();
        for (var criterion : criteria) {
            if (!ids.add(criterion.id())) {
                throw PlanningRefusedException.invalid(
                        "Two criteria have the ID " + criterion.id(), criterion.id());
            }
        }
    }
}
