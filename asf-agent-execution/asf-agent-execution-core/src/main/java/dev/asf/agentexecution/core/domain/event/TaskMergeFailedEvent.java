package dev.asf.agentexecution.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** The changes of a task could not be merged. Other contexts see it as {@code TaskMergeFailed}. */
public class TaskMergeFailedEvent extends DomainEvent {

    private final UUID mergeId;
    private final WorkItemId workItemId;
    private final String stage;
    private final String task;
    private final RunId runId;
    private final String reason;

    private TaskMergeFailedEvent(
            UUID mergeId, WorkItemId workItemId, String stage, String task, RunId runId, String reason) {
        super(ZonedDateTime.now(), mergeId.toString());
        this.mergeId = mergeId;
        this.workItemId = workItemId;
        this.stage = stage;
        this.task = task;
        this.runId = runId;
        this.reason = reason;
    }

    public static TaskMergeFailedEvent of(
            UUID mergeId, WorkItemId workItemId, String stage, String task, RunId runId, String reason) {
        return new TaskMergeFailedEvent(mergeId, workItemId, stage, task, runId, reason);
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

    public String reason() {
        return reason;
    }
}
