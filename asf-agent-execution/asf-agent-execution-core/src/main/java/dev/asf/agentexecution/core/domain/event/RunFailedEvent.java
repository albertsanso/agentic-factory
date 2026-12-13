package dev.asf.agentexecution.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** The run ended without success. Other contexts see it as {@code RunFailed}. */
public class RunFailedEvent extends DomainEvent {

    private final RunId runId;
    private final WorkItemId workItemId;
    private final String stage;
    private final String reason;

    private RunFailedEvent(RunId runId, WorkItemId workItemId, String stage, String reason) {
        super(ZonedDateTime.now(), runId.toString());
        this.runId = runId;
        this.workItemId = workItemId;
        this.stage = stage;
        this.reason = reason;
    }

    public static RunFailedEvent of(RunId runId, WorkItemId workItemId, String stage, String reason) {
        return new RunFailedEvent(runId, workItemId, stage, reason);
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
}
