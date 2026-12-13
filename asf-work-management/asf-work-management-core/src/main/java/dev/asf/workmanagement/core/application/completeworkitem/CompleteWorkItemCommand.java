package dev.asf.workmanagement.core.application.completeworkitem;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Repeating it leaves the work item unchanged. */
public class CompleteWorkItemCommand extends DomainCommand {

    private final WorkItemId workItemId;

    public CompleteWorkItemCommand(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
