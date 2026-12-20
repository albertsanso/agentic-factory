package dev.asf.agentexecution.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A worker claimed the run. Other contexts see it as {@code RunStarted}. */
public class RunStartedEvent extends DomainEvent {

    private final RunId runId;
    private final WorkItemId workItemId;
    private final String stage;
    private final int attempt;
    private final String agentRole;
    private final String agentVersion;

    private RunStartedEvent(
            RunId runId, WorkItemId workItemId, String stage, int attempt, String agentRole, String agentVersion) {
        super(ZonedDateTime.now(), runId.toString());
        this.runId = runId;
        this.workItemId = workItemId;
        this.stage = stage;
        this.attempt = attempt;
        this.agentRole = agentRole;
        this.agentVersion = agentVersion;
    }

    public static RunStartedEvent of(
            RunId runId, WorkItemId workItemId, String stage, int attempt, String agentRole, String agentVersion) {
        return new RunStartedEvent(runId, workItemId, stage, attempt, agentRole, agentVersion);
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
}
