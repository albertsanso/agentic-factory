package dev.asf.changedelivery.core.application.withdrawchangeset;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** The work item was cancelled: its pull request is closed and its branch deleted, if it has any. */
public class WithdrawChangeSetCommand extends DomainCommand {

    private final WorkItemId workItemId;

    public WithdrawChangeSetCommand(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
