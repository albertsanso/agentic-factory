package dev.asf.workmanagement.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A person asked for a stage to run. Other contexts see it as {@code StageRequested}. */
public class StageRequestedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final String stage;
    private final RunId runId;

    private StageRequestedEvent(WorkItemId workItemId, String stage, RunId runId) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.stage = stage;
        this.runId = runId;
    }

    public static StageRequestedEvent of(WorkItemId workItemId, String stage, RunId runId) {
        return new StageRequestedEvent(workItemId, stage, runId);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }

    public RunId runId() {
        return runId;
    }
}
