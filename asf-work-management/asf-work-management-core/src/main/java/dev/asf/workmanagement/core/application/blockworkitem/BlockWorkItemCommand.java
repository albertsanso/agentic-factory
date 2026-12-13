package dev.asf.workmanagement.core.application.blockworkitem;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Repeating it leaves the work item unchanged. */
public class BlockWorkItemCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String reason;

    public BlockWorkItemCommand(WorkItemId workItemId, String reason) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.reason = reason;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String reason() {
        return reason;
    }
}
