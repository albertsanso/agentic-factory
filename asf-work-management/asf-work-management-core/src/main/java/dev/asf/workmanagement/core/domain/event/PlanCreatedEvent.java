package dev.asf.workmanagement.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** The tasks of a plan are about to start. */
public class PlanCreatedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final RunId runId;
    private final int tasks;

    private PlanCreatedEvent(WorkItemId workItemId, RunId runId, int tasks) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.runId = runId;
        this.tasks = tasks;
    }

    public static PlanCreatedEvent of(WorkItemId workItemId, RunId runId, int tasks) {
        return new PlanCreatedEvent(workItemId, runId, tasks);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public RunId runId() {
        return runId;
    }

    public int tasks() {
        return tasks;
    }
}
