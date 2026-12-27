package dev.asf.preview.core.application.startpreview;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Starts a preview of a work item. One that is live already is left as it is, so both who asked can open it. */
public class StartPreviewCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String user;

    public StartPreviewCommand(WorkItemId workItemId, String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.user = user;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String user() {
        return user;
    }
}
