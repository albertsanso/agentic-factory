package dev.asf.agentexecution.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A worker claimed the run. Other contexts see it as {@code RunStarted}. */
public class RunStartedEvent extends DomainEvent {

    private final String task;
    private final RunId runId;
    private final WorkItemId workItemId;
    private final String stage;
    private final int attempt;
    private final String agentRole;
    private final String agentVersion;

    private RunStartedEvent(
            RunId runId, WorkItemId workItemId, String stage, int attempt, String agentRole, String agentVersion, String task) {
        super(ZonedDateTime.now(), runId.toString());
        this.task = task;
        this.runId = runId;
        this.workItemId = workItemId;
        this.stage = stage;
        this.attempt = attempt;
        this.agentRole = agentRole;
        this.agentVersion = agentVersion;
    }

    public static RunStartedEvent of(
            RunId runId, WorkItemId workItemId, String stage, int attempt, String agentRole, String agentVersion, String task) {
        return new RunStartedEvent(runId, workItemId, stage, attempt, agentRole, agentVersion, task);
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

    public int attempt() {
        return attempt;
    }

    public String agentRole() {
        return agentRole;
    }

    public String agentVersion() {
        return agentVersion;
    }

    /** The ID of the task of a plan that the run worked on, or null. */
    public String task() {
        return task;
    }
}
