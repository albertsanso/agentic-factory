package dev.asf.agentexecution.core.application.recordworkitemend;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** A work item is done or cancelled. Repeating it has no effect: the first time counts. */
public class RecordWorkItemEndCommand extends DomainCommand {

    private final WorkItemId workItemId;

    public RecordWorkItemEndCommand(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
