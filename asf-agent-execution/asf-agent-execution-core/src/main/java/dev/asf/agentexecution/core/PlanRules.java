package dev.asf.agentexecution.core;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** What the schema of a plan cannot say about it. */
final class PlanRules {

    static final int MAX_TASKS = 12;

    /** It names a stage of artifacts and is shown to people, so it is short and has no slash. */
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,19}");

    private PlanRules() {}

    /**
     * @param criteria the IDs of the approved acceptance criteria, each of which some task must serve
     * @return what is wrong with the plan, or empty
     */
    static Optional<String> problem(PlanDetails.Content plan, List<String> criteria) {
        if (plan.tasks().isEmpty()) {
            return Optional.of("The plan has no tasks");
        }
        if (plan.tasks().size() > MAX_TASKS) {
            return Optional.of(
                    "The plan has %d tasks, and at most %d are allowed".formatted(plan.tasks().size(), MAX_TASKS));
        }
        var tasks = new LinkedHashMap<String, PlanDetails.Task>();
        for (var task : plan.tasks()) {
            if (!ID.matcher(task.id()).matches()) {
                return Optional.of(("The plan has a task with the ID '%s': an ID has up to 20 letters, digits, - and _")
                        .formatted(task.id()));
            }
            if (task.title().isBlank() || task.description().isBlank()) {
                return Optional.of("The task %s of the plan has no title or no description".formatted(task.id()));
            }
            if (tasks.put(task.id(), task) != null) {
                return Optional.of("The plan has two tasks with the ID " + task.id());
            }
        }
        for (var task : plan.tasks()) {
            for (var dependency : task.dependsOn()) {
                if (!tasks.containsKey(dependency)) {
                    return Optional.of("The task %s of the plan depends on %s, which is no task of it"
                            .formatted(task.id(), dependency));
                }
            }
        }
        var circle = circle(plan.tasks());
        if (!circle.isEmpty()) {
            return Optional.of("Tasks of the plan depend on each other in a circle, so none of them can start: "
                    + String.join(", ", circle));
        }
        var served = new HashSet<String>();
        plan.tasks().forEach(task -> served.addAll(task.criteria()));
        var missing = criteria.stream().filter(criterion -> !served.contains(criterion)).toList();
        return missing.isEmpty()
                ? Optional.empty()
                : Optional.of("No task of the plan serves the acceptance criterion " + String.join(", ", missing));
    }

    /** The tasks that never become ready when every ready one is done. */
    private static List<String> circle(List<PlanDetails.Task> tasks) {
        Set<String> done = new HashSet<>();
        while (true) {
            var ready = tasks.stream()
                    .filter(task -> !done.contains(task.id()) && done.containsAll(task.dependsOn()))
                    .map(PlanDetails.Task::id)
                    .toList();
            if (ready.isEmpty()) {
                return tasks.stream().map(PlanDetails.Task::id).filter(id -> !done.contains(id)).toList();
            }
            done.addAll(ready);
        }
    }
}
