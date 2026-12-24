package dev.asf.agentexecution.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** The changes of a task conflict with the change of the work item. Other contexts see it as {@code TaskMergeConflict}. */
public class TaskMergeConflictEvent extends DomainEvent {

    private final UUID mergeId;
    private final WorkItemId workItemId;
    private final String stage;
    private final String task;
    private final RunId runId;
    private final List<String> files;

    private TaskMergeConflictEvent(
            UUID mergeId, WorkItemId workItemId, String stage, String task, RunId runId, List<String> files) {
        super(ZonedDateTime.now(), mergeId.toString());
        this.mergeId = mergeId;
        this.workItemId = workItemId;
        this.stage = stage;
        this.task = task;
        this.runId = runId;
        this.files = files;
    }

    public static TaskMergeConflictEvent of(
            UUID mergeId, WorkItemId workItemId, String stage, String task, RunId runId, List<String> files) {
        return new TaskMergeConflictEvent(mergeId, workItemId, stage, task, runId, files);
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

    public List<String> files() {
        return files;
    }
}
