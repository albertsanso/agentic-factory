package dev.asf.workmanagement.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** The failed build of a diagnosis is to be read. {@code requester} is null when a retry asks again. */
public class DiagnosisRequestedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final String requester;
    private final String repository;
    private final Integer pullRequest;
    private final String commit;

    private DiagnosisRequestedEvent(
            WorkItemId workItemId, String requester, String repository, Integer pullRequest, String commit) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.requester = requester;
        this.repository = repository;
        this.pullRequest = pullRequest;
        this.commit = commit;
    }

    public static DiagnosisRequestedEvent of(
            WorkItemId workItemId, String requester, String repository, Integer pullRequest, String commit) {
        return new DiagnosisRequestedEvent(workItemId, requester, repository, pullRequest, commit);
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

    public Integer pullRequest() {
        return pullRequest;
    }

    public String commit() {
        return commit;
    }
}
