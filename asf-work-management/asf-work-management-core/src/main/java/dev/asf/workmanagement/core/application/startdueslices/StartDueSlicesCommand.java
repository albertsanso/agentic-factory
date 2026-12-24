package dev.asf.workmanagement.core.application.startdueslices;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Starts what waited for the work item {@code workItemId}, if that implements a requirement. Answers with the number of new work items. */
public class StartDueSlicesCommand extends DomainCommand {

    private final WorkItemId workItemId;

    public StartDueSlicesCommand(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
