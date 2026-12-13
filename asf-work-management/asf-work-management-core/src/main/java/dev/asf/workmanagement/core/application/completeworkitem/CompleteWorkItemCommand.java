package dev.asf.workmanagement.core.application.completeworkitem;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Repeating it leaves the work item unchanged. Ignored unless the work item waits for the run {@code runId}. */
public class CompleteWorkItemCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final RunId runId;

    public CompleteWorkItemCommand(WorkItemId workItemId, RunId runId) {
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
