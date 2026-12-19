package dev.asf.governance.core.application.withdrawgates;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Withdraws the open gates of a work item. */
public class WithdrawGatesCommand extends DomainCommand {

    private final WorkItemId workItemId;

    public WithdrawGatesCommand(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
