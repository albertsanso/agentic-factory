package dev.asf.workmanagement.core.application.mergeworkitem;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** People merged the pull request. Repeating it has no effect. */
public class MergeWorkItemCommand extends DomainCommand {

    private final WorkItemId workItemId;

    public MergeWorkItemCommand(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
