package dev.asf.workmanagement.core.application.awaitapproval;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * The stage that succeeded with the run {@code runId} waits for people. Repeating it leaves the work item
 * unchanged and gives the same answer: whether its gate may open.
 */
public class AwaitApprovalCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final RunId runId;

    public AwaitApprovalCommand(WorkItemId workItemId, RunId runId) {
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
