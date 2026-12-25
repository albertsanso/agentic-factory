package dev.asf.workmanagement.core.application.blockworkitem;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Repeating it leaves the work item unchanged. Ignored unless the work item waits for the run {@code runId}. */
public class BlockWorkItemCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final RunId runId;
    private final String reason;
    private final List<String> roundsUsedBy;

    public BlockWorkItemCommand(WorkItemId workItemId, RunId runId, String reason, List<String> roundsUsedBy) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.runId = runId;
        this.reason = reason;
        this.roundsUsedBy = List.copyOf(roundsUsedBy);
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

    /** The agent roles that took part in the rework rounds if these are used up; otherwise empty. */
    public List<String> roundsUsedBy() {
        return roundsUsedBy;
    }
}
