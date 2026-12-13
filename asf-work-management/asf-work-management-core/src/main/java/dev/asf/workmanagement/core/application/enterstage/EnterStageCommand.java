package dev.asf.workmanagement.core.application.enterstage;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Repeating it leaves the work item unchanged. */
public class EnterStageCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String stage;

    public EnterStageCommand(WorkItemId workItemId, String stage) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.stage = stage;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }
}
