package dev.asf.workmanagement.core.application.blockworkitem;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Repeating it leaves the work item unchanged. Ignored unless the work item waits for the run {@code runId}. */
public class BlockWorkItemCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final RunId runId;
    private final String reason;

    public BlockWorkItemCommand(WorkItemId workItemId, RunId runId, String reason) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.runId = runId;
        this.reason = reason;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public RunId runId() {
        return runId;
    }

    public String reason() {
        return reason;
    }
}
