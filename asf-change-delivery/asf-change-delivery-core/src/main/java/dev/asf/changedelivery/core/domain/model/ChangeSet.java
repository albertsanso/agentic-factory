package dev.asf.changedelivery.core.domain.model;

import dev.asf.changedelivery.core.domain.model.FeedbackKind;
import dev.asf.changedelivery.core.domain.event.DeliveryFailedEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestClosedEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestFeedbackEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestMergedEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestOpenedEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: the delivery of the change of one work item, which is one branch and one pull request. There
 * is one per work item, which is what keeps a repeated request from opening a second pull request. Once the
 * pull request is open it follows it until people merge or close it.
 */
public class ChangeSet extends Entity {

    private final WorkItemId workItemId;
    private RunId runId;
    private final String repository;
    private String baseCommit;
    private String digest;
    private final String branch;
    private String commit;
    private Integer number;
    private String url;
    private ChangeSetStatus status;
    private String reason;
    private final Instant createdAt;
    private Follow follow;
    private MergeState merging = MergeState.NONE;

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
            Instant createdAt,
            Follow follow) {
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
        this.follow = Objects.requireNonNull(follow, "follow must not be null");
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
                createdAt,
                Follow.NONE);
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
            Instant createdAt,
            Follow follow) {
        return new ChangeSet(
                workItemId, runId, repository, baseCommit, digest, branch, commit, number, url, status, reason,
                createdAt, follow);
    }

    /** A change set loaded from storage, with what is known about merging it: no events. */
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
            Instant createdAt,
            Follow follow,
            MergeState merging) {
        var changeSet = createExisting(
                workItemId, runId, repository, baseCommit, digest, branch, commit, number, url, status, reason,
                createdAt, follow);
        changeSet.merging = Objects.requireNonNull(merging, "merging must not be null");
        return changeSet;
    }

    /** What the last look found about merging without a person; null where the project does not allow it. */
    public void outlook(MergeState.Outlook outlook) {
        if (followed()) {
            merging = new MergeState(outlook, merging.grounds(), merging.automatic());
        }
    }

    /** The factory is about to ask for the merge. Returns false unless the pull request is open. */
    public boolean asking(MergeState.Grounds grounds) {
        if (status != ChangeSetStatus.OPEN) {
            return false;
        }
        merging = new MergeState(merging.outlook(), grounds, merging.automatic());
        return true;
    }

    public MergeState merging() {
        return merging;
    }

    /** The branch holds the commit. A withdrawn change set remembers it too, as there is a branch to delete. */
    public void pushed(String commitId) {
        if (status == ChangeSetStatus.REQUESTED || status == ChangeSetStatus.WITHDRAWN) {
            commit = Objects.requireNonNull(commitId, "commitId must not be null");
            follow = follow.withFactoryCommits(List.of(commitId)).withDeliveredHead(commitId).withSeenHead(null);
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
        if (status == ChangeSetStatus.REQUESTED) {
            number = pullRequestNumber;
            url = pullRequestUrl;
            status = ChangeSetStatus.OPEN;
            reason = null;
            publishEvent(PullRequestOpenedEvent.of(workItemId, runId, number, url));
        }
        return true;
    }

    /**
     * The delivery of the run {@code run} updates the open pull request, with the change {@code base} and
     * {@code changeDigest}, at {@code at}. The date is that of the commit of the round, so it stays the one that
     * was first chosen for this run. Returns whether the pull request can be updated: not after a merge, a closing
     * or a cancel.
     */
    public boolean updating(RunId run, String base, String changeDigest, Instant at) {
        if (number == null || status != ChangeSetStatus.REVISING && status != ChangeSetStatus.OPEN
                && status != ChangeSetStatus.FAILED) {
            return false;
        }
        if (!run.equals(runId) || follow.roundAt() == null || status != ChangeSetStatus.REVISING) {
            follow = follow.withRoundAt(at);
        }
        runId = run;
        baseCommit = base;
        digest = changeDigest;
        status = ChangeSetStatus.REVISING;
        reason = null;
        return true;
    }

    /**
     * The branch holds {@code head} after the update, which the factory made with the commits {@code made}. Records
     * the pull request as open again for the run that it waits for. Returns false if it was merged, closed or
     * withdrawn in the meantime.
     */
    public boolean updated(String head, List<String> made) {
        return updated(head, made, false);
    }

    /** As {@link #updated(String, List)}; {@code merged} says that {@code head} also merges what people pushed. */
    public boolean updated(String head, List<String> made, boolean merged) {
        if (status != ChangeSetStatus.REVISING) {
            return status == ChangeSetStatus.OPEN;
        }
        commit = Objects.requireNonNull(head, "head must not be null");
        follow = follow.withFactoryCommits(made)
                .withDeliveredHead(merged ? null : commit)
                .withSeenHead(null);
        status = ChangeSetStatus.OPEN;
        publishEvent(PullRequestOpenedEvent.of(workItemId, runId, number, url));
        return true;
    }

    /**
     * Feedback came in on the open pull request and the branch was imported as the starting point of the next
     * round. Returns false, and changes nothing, unless the pull request is open.
     */
    public boolean feedbackReturned(
            FeedbackRecord returned,
            String head,
            String base,
            boolean conflict,
            Set<String> people,
            long reviewId,
            String checksHead,
            String conflictBase) {
        if (status != ChangeSetStatus.OPEN) {
            return false;
        }
        status = ChangeSetStatus.REVISING;
        commit = head;
        follow = follow.imported(head, base, conflict, people, reviewId, checksHead, conflictBase, returned);
        publishEvent(PullRequestFeedbackEvent.of(
                workItemId, runId, returned.id(), returned.kinds(), returned.text(), returned.countsAsRound()));
        return true;
    }

    /** The pull request was looked at, and nothing needed to change. */
    public void checked(Instant at) {
        follow = follow.withCheckedAt(at);
    }

    /** The head that the branch of the pull request had when it was looked at. */
    public void saw(String head) {
        if (followed() && head != null) {
            follow = follow.withSeenHead(head);
        }
    }

    /** The head of the branch as last seen; until a check saw one, the commit that the factory pushed. */
    public String head() {
        return follow.seenHead() != null ? follow.seenHead() : commit;
    }

    /** People merged the pull request. Returns whether this recorded it. */
    public boolean merged(String mergeCommitId, String mergedBy, Instant at) {
        return merged(mergeCommitId, mergedBy, false, at);
    }

    /**
     * The pull request was merged, by the factory if {@code automatic}: then with the grounds of its request. Returns
     * whether this recorded it.
     */
    public boolean merged(String mergeCommitId, String mergedBy, boolean automatic, Instant at) {
        if (!followed()) {
            return false;
        }
        status = ChangeSetStatus.MERGED;
        reason = null;
        follow = follow.withMergeCommit(mergeCommitId).withCheckedAt(at);
        // What a request rested on says nothing about a merge by a person.
        var grounds = automatic ? merging.grounds() : null;
        merging = new MergeState(
                automatic ? new MergeState.Outlook(MergeState.Standing.MERGED, List.of(), null) : null,
                grounds,
                automatic);
        publishEvent(PullRequestMergedEvent.of(workItemId, mergeCommitId, mergedBy, automatic, grounds));
        return true;
    }

    /** What the commits of the merged branch show: whether people changed anything but bring in the base branch. */
    public void mergedWith(boolean commitsOfPeople) {
        if (status == ChangeSetStatus.MERGED) {
            follow = follow.withPeopleCommitted(commitsOfPeople);
        }
    }

    /** People closed the pull request without merging it. Returns whether this recorded it. */
    public boolean closed(Instant at) {
        if (!followed()) {
            return false;
        }
        status = ChangeSetStatus.CLOSED;
        reason = null;
        follow = follow.withCheckedAt(at);
        publishEvent(PullRequestClosedEvent.of(workItemId));
        return true;
    }

    /** Whether the pull request is open on the platform, as far as the factory knows. */
    private boolean followed() {
        return number != null
                && (status == ChangeSetStatus.OPEN
                        || status == ChangeSetStatus.REVISING
                        || status == ChangeSetStatus.FAILED);
    }

    /** Whether the factory checks the pull request on the platform. */
    public boolean isFollowed() {
        return followed();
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
        if (status == ChangeSetStatus.REQUESTED || status == ChangeSetStatus.REVISING) {
            status = ChangeSetStatus.FAILED;
            reason = Objects.requireNonNull(why, "why must not be null");
            publishEvent(DeliveryFailedEvent.of(workItemId, runId, reason));
        }
    }

    /** A person retried a failed delivery for the run {@code run}. */
    public void again(RunId run) {
        if (status == ChangeSetStatus.FAILED) {
            // With a pull request, only its update repeats.
            status = number == null ? ChangeSetStatus.REQUESTED : ChangeSetStatus.REVISING;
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

    /** The work item was cancelled. A merged or closed pull request stays as it is. */
    public void withdraw() {
        if (status != ChangeSetStatus.MERGED && status != ChangeSetStatus.CLOSED) {
            status = ChangeSetStatus.WITHDRAWN;
        }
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

    public Follow follow() {
        return follow;
    }
}
