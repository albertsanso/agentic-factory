package dev.asf.agentexecution.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** The run found defects in the work it checked. Other contexts see it as {@code DefectsFound}. */
public class DefectsFoundEvent extends DomainEvent {

    private final String task;
    private final RunId runId;
    private final WorkItemId workItemId;
    private final String stage;
    private final String findings;
    private final String agentRole;
    private final int attempts;

    private DefectsFoundEvent(RunId runId, WorkItemId workItemId, String stage, String findings, String agentRole, int attempts, String task) {
        super(ZonedDateTime.now(), runId.toString());
        this.task = task;
        this.agentRole = agentRole;
        this.attempts = attempts;
        this.runId = runId;
        this.workItemId = workItemId;
        this.stage = stage;
        this.findings = findings;
    }

    public static DefectsFoundEvent of(
            RunId runId, WorkItemId workItemId, String stage, String findings, String agentRole, int attempts, String task) {
        return new DefectsFoundEvent(runId, workItemId, stage, findings, agentRole, attempts, task);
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

    public String findings() {
        return findings;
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
