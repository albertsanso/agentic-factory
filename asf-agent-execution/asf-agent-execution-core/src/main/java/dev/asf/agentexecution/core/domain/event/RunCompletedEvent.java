package dev.asf.agentexecution.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** The run succeeded. Other contexts see it as {@code RunCompleted}. */
public class RunCompletedEvent extends DomainEvent {

    private final String task;
    private final RunId runId;
    private final WorkItemId workItemId;
    private final String stage;
    private final String agentRole;
    private final int attempts;

    private RunCompletedEvent(RunId runId, WorkItemId workItemId, String stage, String agentRole, int attempts, String task) {
        super(ZonedDateTime.now(), runId.toString());
        this.task = task;
        this.agentRole = agentRole;
        this.attempts = attempts;
        this.runId = runId;
        this.workItemId = workItemId;
        this.stage = stage;
    }

    public static RunCompletedEvent of(
            RunId runId, WorkItemId workItemId, String stage, String agentRole, int attempts, String task) {
        return new RunCompletedEvent(runId, workItemId, stage, agentRole, attempts, task);
    }

    public RunId runId() {
        return runId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }

    public String agentRole() {
        return agentRole;
    }

    /** How often the run was claimed. */
    public int attempts() {
        return attempts;
    }

    /** The ID of the task of a plan that the run worked on, or null. */
    public String task() {
        return task;
    }
}
