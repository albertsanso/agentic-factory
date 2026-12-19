package dev.asf.workmanagement.core.application.retryworkitem;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Runs the blocked stage again. Fails with a {@code WorkItemRejection}. */
public class RetryWorkItemCommand extends DomainCommand {

    private final WorkItemId workItemId;

    public RetryWorkItemCommand(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
