package dev.asf.quality.core.application.withdrawverifications;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** The work item no longer needs the results that are not there yet. */
public class WithdrawVerificationsCommand extends DomainCommand {

    private final WorkItemId workItemId;

    public WithdrawVerificationsCommand(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
