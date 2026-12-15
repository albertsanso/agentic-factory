package dev.asf.changedelivery.core.application.deliverchange;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** The change of the work item is to become a pull request; {@code runId} is the run that it waits for. Repeating it opens no second one. */
public class DeliverChangeCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final RunId runId;

    public DeliverChangeCommand(WorkItemId workItemId, RunId runId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.runId = runId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public RunId runId() {
        return runId;
    }
}
