package dev.asf.workmanagement.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** All tasks of a plan are part of the change of the work item. */
public class TasksFinishedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final String stage;
    private final RunId pass;

    private TasksFinishedEvent(WorkItemId workItemId, String stage, RunId pass) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.stage = stage;
        this.pass = pass;
    }

    public static TasksFinishedEvent of(WorkItemId workItemId, String stage, RunId pass) {
        return new TasksFinishedEvent(workItemId, stage, pass);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }

    public RunId pass() {
        return pass;
    }
}
