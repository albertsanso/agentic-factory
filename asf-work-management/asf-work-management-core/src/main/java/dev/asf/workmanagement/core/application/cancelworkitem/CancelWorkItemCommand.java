package dev.asf.workmanagement.core.application.cancelworkitem;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Ends a work item that is not done. Repeating it has no effect. Fails with a {@code WorkItemRejection}. */
public class CancelWorkItemCommand extends DomainCommand {

    private final WorkItemId workItemId;

    public CancelWorkItemCommand(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
