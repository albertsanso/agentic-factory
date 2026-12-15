package dev.asf.workmanagement.core.application.awaitreview;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** The pull request of the run {@code runId} is open. Repeating it changes nothing; answers whether the work item entered review. */
public class AwaitReviewCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final RunId runId;

    public AwaitReviewCommand(WorkItemId workItemId, RunId runId) {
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
