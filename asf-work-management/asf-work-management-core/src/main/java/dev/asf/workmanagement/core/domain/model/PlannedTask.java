package dev.asf.workmanagement.core.domain.model;

import java.util.List;
import java.util.Objects;

/** What a plan says about one task. */
public record PlannedTask(String id, String title, List<String> dependsOn, List<String> criteria) {

    public PlannedTask {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(title, "title must not be null");
        dependsOn = List.copyOf(dependsOn);
        criteria = List.copyOf(criteria);
    }
}
