package dev.asf.workmanagement.core.application.pauseworkitem;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Holds back the next stage of a work item. Fails with a {@code WorkItemRejection}. */
public class PauseWorkItemCommand extends DomainCommand {

    private final WorkItemId workItemId;

    public PauseWorkItemCommand(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
