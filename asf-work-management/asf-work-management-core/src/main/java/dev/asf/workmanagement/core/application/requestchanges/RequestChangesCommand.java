package dev.asf.workmanagement.core.application.requestchanges;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Returns to {@code stage} because a person asked for changes to what the run {@code after} produced. Repeating
 * it leaves the work item unchanged and gives the same answer: whether the run {@code runId} may be requested.
 */
public class RequestChangesCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String stage;
    private final RunId runId;
    private final RunId after;
    private final String comment;

    public RequestChangesCommand(WorkItemId workItemId, String stage, RunId runId, RunId after, String comment) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.stage = stage;
        this.runId = runId;
        this.after = after;
        this.comment = comment;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }

    public RunId runId() {
        return runId;
    }

    public RunId after() {
        return after;
    }

    public String comment() {
        return comment;
    }
}
