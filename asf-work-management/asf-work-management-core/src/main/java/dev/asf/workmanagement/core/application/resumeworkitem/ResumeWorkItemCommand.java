package dev.asf.workmanagement.core.application.resumeworkitem;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Lets a paused work item continue. Fails with a {@code WorkItemRejection}. */
public class ResumeWorkItemCommand extends DomainCommand {

    private final WorkItemId workItemId;

    public ResumeWorkItemCommand(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
