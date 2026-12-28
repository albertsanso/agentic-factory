package dev.asf.preview.core.application.stoppreview;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Ends the live preview of a work item, if it has one: {@code user} stops it, or is null if the factory does. */
public class StopPreviewCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String user;
    private final String reason;

    public StopPreviewCommand(WorkItemId workItemId, String user, String reason) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.user = user;
        this.reason = reason;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String user() {
        return user;
    }

    public String reason() {
        return reason;
    }
}
