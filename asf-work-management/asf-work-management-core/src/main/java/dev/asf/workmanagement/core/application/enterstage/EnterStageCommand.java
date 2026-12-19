package dev.asf.workmanagement.core.application.enterstage;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Repeating it leaves the work item unchanged and gives the same answer: whether the run {@code runId} may
 * be requested. {@code after} is the run whose outcome led to it, or null for the first stage.
 */
public class EnterStageCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String stage;
    private final RunId runId;
    private final RunId after;

    public EnterStageCommand(WorkItemId workItemId, String stage, RunId runId, RunId after) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.stage = stage;
        this.runId = runId;
        this.after = after;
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
}
