package dev.asf.workmanagement.core.application.closeworkitem;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** People closed the pull request without merging it. Repeating it has no effect. */
public class CloseWorkItemCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String reason;

    public CloseWorkItemCommand(WorkItemId workItemId, String reason) {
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
