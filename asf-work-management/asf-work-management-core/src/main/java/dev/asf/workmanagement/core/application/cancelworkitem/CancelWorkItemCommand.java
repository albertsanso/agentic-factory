package dev.asf.workmanagement.core.application.cancelworkitem;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Ends a work item that is not done. Repeating it has no effect. Fails with a {@code WorkItemRejection}. */
public class CancelWorkItemCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String actor;

    public CancelWorkItemCommand(WorkItemId workItemId, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.actor = java.util.Objects.requireNonNull(actor, "actor must not be null");
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    /** The authenticated person who asked. */
    public String actor() {
        return actor;
    }
}
