package dev.asf.operations.core.application.proposerollback;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** A work item is blocked. After a regression, the rollback is proposed even so. */
public class ProposeRollbackCommand extends DomainCommand {

    private final UUID workItemId;

    public ProposeRollbackCommand(UUID workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public UUID workItemId() {
        return workItemId;
    }
}
