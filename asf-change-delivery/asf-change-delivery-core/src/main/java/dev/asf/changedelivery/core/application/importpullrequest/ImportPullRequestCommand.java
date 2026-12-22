package dev.asf.changedelivery.core.application.importpullrequest;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** The pull request of a review is to become the starting point of its runs. Repeating it imports once. */
public class ImportPullRequestCommand extends DomainCommand {

    private final WorkItemId workItemId;

    public ImportPullRequestCommand(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
