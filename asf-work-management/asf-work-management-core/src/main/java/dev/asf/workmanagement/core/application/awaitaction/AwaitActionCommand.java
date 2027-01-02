package dev.asf.workmanagement.core.application.awaitaction;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Answers with the run that the work item waits for, or nothing if it cannot wait. */
public class AwaitActionCommand extends DomainCommand {

    private final WorkItemId id;
    private final RunId run;

    public AwaitActionCommand(WorkItemId id, RunId run) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.id = id;
        this.run = run;
    }

    public WorkItemId workItemId() {
        return id;
    }

    public RunId runId() {
        return run;
    }
}
