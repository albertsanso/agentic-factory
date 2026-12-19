package dev.asf.agentexecution.core.application.cancelruns;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Cancels every run of a work item that has not ended. Repeating it has no effect. */
public class CancelRunsCommand extends DomainCommand {

    private final WorkItemId workItemId;

    public CancelRunsCommand(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
