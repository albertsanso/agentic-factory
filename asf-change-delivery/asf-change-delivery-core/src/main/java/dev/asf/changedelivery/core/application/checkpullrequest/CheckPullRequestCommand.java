package dev.asf.changedelivery.core.application.checkpullrequest;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Looks at the pull request of a work item on the platform, and records what happened to it: a merge, a closing,
 * or feedback for the agents. Repeating it records nothing twice.
 */
public class CheckPullRequestCommand extends DomainCommand {

    private final WorkItemId workItemId;

    public CheckPullRequestCommand(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
