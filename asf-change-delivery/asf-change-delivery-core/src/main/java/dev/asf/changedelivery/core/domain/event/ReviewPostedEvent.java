package dev.asf.changedelivery.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** The review is on the pull request. {@code commit} is what was reviewed. */
public class ReviewPostedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final RunId runId;
    private final int number;
    private final String url;
    private final String commit;

    private ReviewPostedEvent(WorkItemId workItemId, RunId runId, int number, String url, String commit) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.runId = runId;
        this.number = number;
        this.url = url;
        this.commit = commit;
    }

    public static ReviewPostedEvent of(WorkItemId workItemId, RunId runId, int number, String url, String commit) {
        return new ReviewPostedEvent(workItemId, runId, number, url, commit);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public RunId runId() {
        return runId;
    }

    public int number() {
        return number;
    }

    public String url() {
        return url;
    }

    public String commit() {
        return commit;
    }
}
