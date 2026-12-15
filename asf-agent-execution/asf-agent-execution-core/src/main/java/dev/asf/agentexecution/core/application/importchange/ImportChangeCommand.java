package dev.asf.agentexecution.core.application.importchange;

import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Makes {@code changes} the starting point of later runs. Repeating an {@code importId} has no effect. */
public class ImportChangeCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final UUID importId;
    private final RunChanges changes;

    public ImportChangeCommand(WorkItemId workItemId, UUID importId, RunChanges changes) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.importId = importId;
        this.changes = changes;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public UUID importId() {
        return importId;
    }

    public RunChanges changes() {
        return changes;
    }
}
