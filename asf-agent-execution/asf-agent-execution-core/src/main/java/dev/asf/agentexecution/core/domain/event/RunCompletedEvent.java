package dev.asf.agentexecution.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** The run succeeded. Other contexts see it as {@code RunCompleted}. */
public class RunCompletedEvent extends DomainEvent {

    private final RunId runId;
    private final WorkItemId workItemId;
    private final String stage;

    private RunCompletedEvent(RunId runId, WorkItemId workItemId, String stage) {
        super(ZonedDateTime.now(), runId.toString());
        this.runId = runId;
        this.workItemId = workItemId;
        this.stage = stage;
    }

    public static RunCompletedEvent of(RunId runId, WorkItemId workItemId, String stage) {
        return new RunCompletedEvent(runId, workItemId, stage);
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
}
