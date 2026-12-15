package dev.asf.workmanagement.core.application.awaitdelivery;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * The last stage that succeeded with the run {@code runId}, and its gate, are passed: the change is to be
 * delivered. Repeating it leaves the work item unchanged and records nothing; the answer is whether delivery was
 * requested by this call.
 */
public class AwaitDeliveryCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final RunId runId;

    public AwaitDeliveryCommand(WorkItemId workItemId, RunId runId) {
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
