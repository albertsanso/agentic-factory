package dev.asf.changedelivery.core.domain.model;

import dev.asf.changedelivery.core.domain.event.DeliveryFailedEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestOpenedEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Objects;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: the delivery of the change of one work item, which is one branch and one pull request. There
 * is one per work item, which is what keeps a repeated request from opening a second pull request.
 */
public class ChangeSet extends Entity {

    private final WorkItemId workItemId;
    private RunId runId;
    private final String repository;
    private final String baseCommit;
    private final String digest;
    private final String branch;
    private String commit;
    private Integer number;
    private String url;
    private ChangeSetStatus status;
    private String reason;
    private final Instant createdAt;

    private ChangeSet(
            WorkItemId workItemId,
            RunId runId,
            String repository,
            String baseCommit,
            String digest,
            String branch,
            String commit,
            Integer number,
            String url,
            ChangeSetStatus status,
            String reason,
            Instant createdAt) {
        this.workItemId = Objects.requireNonNull(workItemId, "workItemId must not be null");
        this.runId = Objects.requireNonNull(runId, "runId must not be null");
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.baseCommit = baseCommit;
        this.digest = digest;
        this.branch = Objects.requireNonNull(branch, "branch must not be null");
        this.commit = commit;
        this.number = number;
        this.url = url;
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.reason = reason;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
    }

    /** The branch of a work item: its name depends on nothing but the ID. */
    public static String branchOf(WorkItemId workItemId) {
        return "asf/" + workItemId;
    }

    /**
     * A delivery that was requested for the run {@code runId}. {@code baseCommit} and {@code digest} identify the
     * change, and are null when there is none.
     */
    public static ChangeSet request(
            WorkItemId workItemId,
            RunId runId,
            String repository,
            String baseCommit,
            String digest,
            Instant createdAt) {
        return new ChangeSet(
                workItemId,
                runId,
                repository,
                baseCommit,
                digest,
                branchOf(workItemId),
                null,
                null,
                null,
                ChangeSetStatus.REQUESTED,
                null,
                createdAt);
    }

    /** A change set loaded from storage: no events. */
    public static ChangeSet createExisting(
            WorkItemId workItemId,
            RunId runId,
            String repository,
            String baseCommit,
            String digest,
            String branch,
            String commit,
            Integer number,
            String url,
            ChangeSetStatus status,
            String reason,
            Instant createdAt) {
        return new ChangeSet(
                workItemId, runId, repository, baseCommit, digest, branch, commit, number, url, status, reason,
                createdAt);
    }

    /** The branch holds the commit. A withdrawn change set remembers it too, as there is a branch to delete. */
    public void pushed(String commitId) {
        if (status == ChangeSetStatus.REQUESTED || status == ChangeSetStatus.WITHDRAWN) {
            commit = Objects.requireNonNull(commitId, "commitId must not be null");
        }
    }

    /**
     * The pull request is open. Returns false, and changes nothing, if the delivery was withdrawn in the
     * meantime: the caller then closes the pull request.
     */
    public boolean opened(int pullRequestNumber, String pullRequestUrl) {
        if (status == ChangeSetStatus.WITHDRAWN) {
            return false;
        }
        if (status != ChangeSetStatus.OPEN) {
            number = pullRequestNumber;
            url = pullRequestUrl;
            status = ChangeSetStatus.OPEN;
            reason = null;
            publishEvent(PullRequestOpenedEvent.of(workItemId, runId, number, url));
        }
        return true;
    }

    /** There is nothing to deliver. */
    public void empty() {
        if (status == ChangeSetStatus.REQUESTED) {
            status = ChangeSetStatus.EMPTY;
            reason = null;
            publishEvent(PullRequestOpenedEvent.of(workItemId, runId, null, null));
        }
    }

    /** Delivery cannot succeed by repeating it. */
    public void failed(String why) {
        if (status == ChangeSetStatus.REQUESTED) {
            status = ChangeSetStatus.FAILED;
            reason = Objects.requireNonNull(why, "why must not be null");
            publishEvent(DeliveryFailedEvent.of(workItemId, runId, reason));
        }
    }

    /** A person retried a failed delivery for the run {@code run}. */
    public void again(RunId run) {
        if (status == ChangeSetStatus.FAILED) {
            status = ChangeSetStatus.REQUESTED;
            reason = null;
            runId = Objects.requireNonNull(run, "run must not be null");
        }
    }

    /** The outcome is recorded again for the run {@code run}, for an event that was lost or came twice. */
    public void republish(RunId run) {
        if (status == ChangeSetStatus.OPEN) {
            publishEvent(PullRequestOpenedEvent.of(workItemId, run, number, url));
        } else if (status == ChangeSetStatus.EMPTY) {
            publishEvent(PullRequestOpenedEvent.of(workItemId, run, null, null));
        }
    }

    /** The work item was cancelled. */
    public void withdraw() {
        status = ChangeSetStatus.WITHDRAWN;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    /** The run that the work item waits for. */
    public RunId runId() {
        return runId;
    }

    public String repository() {
        return repository;
    }

    /** Null if the change is empty. */
    public String baseCommit() {
        return baseCommit;
    }

    /** Null if the change is empty. */
    public String digest() {
        return digest;
    }

    public String branch() {
        return branch;
    }

    /** Null until the branch is pushed. */
    public String commit() {
        return commit;
    }

    public Integer number() {
        return number;
    }

    public String url() {
        return url;
    }

    public ChangeSetStatus status() {
        return status;
    }

    /** Set only while the delivery failed. */
    public String reason() {
        return reason;
    }

    /** Also the date of the commit, so that pushing again pushes the same commit. */
    public Instant createdAt() {
        return createdAt;
    }
}
