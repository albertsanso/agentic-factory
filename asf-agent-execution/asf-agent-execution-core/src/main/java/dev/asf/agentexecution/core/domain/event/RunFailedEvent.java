package dev.asf.agentexecution.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** The run ended without success. Other contexts see it as {@code RunFailed}. */
public class RunFailedEvent extends DomainEvent {

    private final String task;
    private final RunId runId;
    private final WorkItemId workItemId;
    private final String stage;
    private final String reason;
    private final String agentRole;
    private final int attempts;

    private RunFailedEvent(RunId runId, WorkItemId workItemId, String stage, String reason, String agentRole, int attempts, String task) {
        super(ZonedDateTime.now(), runId.toString());
        this.task = task;
        this.agentRole = agentRole;
        this.attempts = attempts;
        this.runId = runId;
        this.workItemId = workItemId;
        this.stage = stage;
        this.reason = reason;
    }

    public static RunFailedEvent of(
            RunId runId, WorkItemId workItemId, String stage, String reason, String agentRole, int attempts, String task) {
        return new RunFailedEvent(runId, workItemId, stage, reason, agentRole, attempts, task);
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

    public String reason() {
        return reason;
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
