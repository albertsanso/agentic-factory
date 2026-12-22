package dev.asf.workmanagement.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/**
 * The pull request of a review is to be imported. {@code requester} is who asked for the review, and null when a
 * retry asks for the import again.
 */
public class ReviewRequestedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final String requester;
    private final String repository;
    private final int pullRequest;

    private ReviewRequestedEvent(WorkItemId workItemId, String requester, String repository, int pullRequest) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.requester = requester;
        this.repository = repository;
        this.pullRequest = pullRequest;
    }

    public static ReviewRequestedEvent of(WorkItemId workItemId, String requester, String repository, int pullRequest) {
        return new ReviewRequestedEvent(workItemId, requester, repository, pullRequest);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String requester() {
        return requester;
    }

    public String repository() {
        return repository;
    }

    public int pullRequest() {
        return pullRequest;
    }
}
