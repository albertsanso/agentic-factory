package dev.asf.workmanagement.core.application.resumeworkitem;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Lets a paused work item continue. Fails with a {@code WorkItemRejection}. */
public class ResumeWorkItemCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String actor;

    public ResumeWorkItemCommand(WorkItemId workItemId, String actor) {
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
