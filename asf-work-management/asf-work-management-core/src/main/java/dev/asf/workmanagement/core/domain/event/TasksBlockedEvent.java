package dev.asf.workmanagement.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** No task of a plan runs or can start, and some are blocked. */
public class TasksBlockedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final String stage;
    private final RunId pass;
    private final String reason;

    private TasksBlockedEvent(WorkItemId workItemId, String stage, RunId pass, String reason) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.stage = stage;
        this.pass = pass;
        this.reason = reason;
    }

    public static TasksBlockedEvent of(WorkItemId workItemId, String stage, RunId pass, String reason) {
        return new TasksBlockedEvent(workItemId, stage, pass, reason);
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

    public String reason() {
        return reason;
    }
}
