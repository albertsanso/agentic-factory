package dev.asf.agentexecution.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;

/**
 * What an agent must do: one stage of a work item, or with {@code planTask} one task of its plan. {@code start} is the
 * pinned state that such a run starts from; it is null for a run of a whole stage, which starts from the newest changes.
 */
public record RunTask(
        WorkItemId workItemId,
        String stage,
        String agentRole,
        String repository,
        String instructions,
        String planTask,
        RunStart start) {

    public RunTask(WorkItemId workItemId, String stage, String agentRole, String repository, String instructions) {
        this(workItemId, stage, agentRole, repository, instructions, null, null);
    }

    public RunTask startingFrom(RunStart pinned) {
        return new RunTask(workItemId, stage, agentRole, repository, instructions, planTask, pinned);
    }

    /**
     * The name that the artifacts of the run are stored under. The ID of a stage has no slash, so that of a task never
     * looks like one.
     */
    public String artifactStage() {
        return planTask == null ? stage : artifactStage(stage, planTask);
    }

    public static String artifactStage(String stage, String planTask) {
        return stage + "/" + planTask;
    }
}
