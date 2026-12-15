package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.model.ChangeSetStatus;
import dev.asf.platform.kernel.WorkItemId;

/** What a query answers: see {@code PullRequestView}. */
public record PullRequestDetails(
        WorkItemId workItemId,
        ChangeSetStatus status,
        Integer number,
        String url,
        String branch,
        String commit,
        String reason) {

    public static PullRequestDetails from(ChangeSet changeSet) {
        return new PullRequestDetails(
                changeSet.workItemId(),
                changeSet.status(),
                changeSet.number(),
                changeSet.url(),
                changeSet.branch(),
                changeSet.commit(),
                changeSet.reason());
    }
}
