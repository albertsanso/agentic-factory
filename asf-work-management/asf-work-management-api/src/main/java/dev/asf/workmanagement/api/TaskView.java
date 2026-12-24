package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.RunId;
import java.util.List;

/**
 * One task of the plan of a work item. {@code reason} says why it is blocked and is null otherwise. {@code runs} are those
 * that worked on it, oldest first, also to resolve conflicts. {@code included} are the IDs of the tasks whose changes were
 * there when it started. Title and reason are what agents wrote.
 */
public record TaskView(
        String id,
        String title,
        List<String> dependsOn,
        List<String> criteria,
        State state,
        String reason,
        List<RunId> runs,
        List<String> included) {

    public enum State {
        WAITING,
        RUNNING,
        MERGING,
        BLOCKED,
        DONE
    }

    public TaskView {
        dependsOn = List.copyOf(dependsOn);
        criteria = List.copyOf(criteria);
        runs = List.copyOf(runs);
        included = List.copyOf(included);
    }
}
