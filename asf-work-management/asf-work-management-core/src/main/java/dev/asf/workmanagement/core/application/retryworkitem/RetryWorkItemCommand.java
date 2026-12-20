package dev.asf.workmanagement.core.application.retryworkitem;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Runs the blocked stage again. Fails with a {@code WorkItemRejection}. */
public class RetryWorkItemCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String actor;

    public RetryWorkItemCommand(WorkItemId workItemId, String actor) {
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
