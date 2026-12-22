package dev.asf.changedelivery.core.application.openreview;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Records a requested review. Fails with the work item of another review of the pull request that has not ended. */
public class OpenReviewCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String repository;
    private final int number;
    private final String url;

    public OpenReviewCommand(WorkItemId workItemId, String repository, int number, String url) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.repository = repository;
        this.number = number;
        this.url = url;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String repository() {
        return repository;
    }

    public int number() {
        return number;
    }

    public String url() {
        return url;
    }
}
