package dev.asf.agentexecution.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** The changes of a task are part of the change of the work item. Other contexts see it as {@code TaskMerged}. */
public class TaskMergedEvent extends DomainEvent {

    private final UUID mergeId;
    private final WorkItemId workItemId;
    private final String stage;
    private final String task;
    private final RunId runId;

    private TaskMergedEvent(
            UUID mergeId, WorkItemId workItemId, String stage, String task, RunId runId) {
        super(ZonedDateTime.now(), mergeId.toString());
        this.mergeId = mergeId;
        this.workItemId = workItemId;
        this.stage = stage;
        this.task = task;
        this.runId = runId;
    }

    public static TaskMergedEvent of(
            UUID mergeId, WorkItemId workItemId, String stage, String task, RunId runId) {
        return new TaskMergedEvent(mergeId, workItemId, stage, task, runId);
    }

    public UUID mergeId() {
        return mergeId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }

    public String task() {
        return task;
    }

    public RunId runId() {
        return runId;
    }
}
