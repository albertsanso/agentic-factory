package dev.asf.issuetracking.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.albertsanso.commons.model.Entity;

/** One setting of the label on an issue, what became of it, and the comments made for it. */
public class TrackedIssue extends Entity {

    private final String label;
    private final String repository;
    private final int number;
    private final TrackerAccount account;
    private final Instant labelledAt;
    /** The user of the factory whose account set the label, or null if it is no user's. */
    private final String user;
    private TrackedStatus status;
    private RefusalReason refusal;
    private boolean queued;
    private WorkItemId workItem;
    private List<WorkItemId> similar;
    private boolean silenced;
    private boolean finished;
    private final List<TrackerComment> comments;

    public TrackedIssue(
            String label,
            String repository,
            int number,
            TrackerAccount account,
            Instant labelledAt,
            String user,
            TrackedStatus status,
            RefusalReason refusal,
            boolean queued,
            WorkItemId workItem,
            List<WorkItemId> similar,
            boolean silenced,
            boolean finished,
            List<TrackerComment> comments) {
        this.label = Objects.requireNonNull(label);
        this.repository = Objects.requireNonNull(repository);
        this.number = number;
        this.account = Objects.requireNonNull(account);
        this.labelledAt = Objects.requireNonNull(labelledAt);
        this.user = user;
        this.status = Objects.requireNonNull(status);
        this.refusal = refusal;
        this.queued = queued;
        this.workItem = workItem;
        this.similar = List.copyOf(similar);
        this.silenced = silenced;
        this.finished = finished;
        this.comments = new ArrayList<>(comments);
    }

    private static TrackedIssue of(
            String label, String repository, int number, TrackerAccount account, Instant at, String user,
            TrackedStatus status) {
        return new TrackedIssue(
                label, repository, number, account, at, user, status, null, false, null, List.of(), false, false,
                List.of());
    }

    /** A label of a user of the factory, whose work has not started. */
    public static TrackedIssue waiting(
            String label, String repository, int number, TrackerAccount account, Instant at, String user) {
        return of(label, repository, number, account, at, Objects.requireNonNull(user), TrackedStatus.WAITING);
    }

    public static TrackedIssue refused(
            String label, String repository, int number, TrackerAccount account, Instant at, RefusalReason reason) {
        var issue = of(label, repository, number, account, at, null, TrackedStatus.REFUSED);
        issue.refusal = reason;
        return issue;
    }

    /** A label set while the work of the issue goes on: nothing follows from it, and nothing is said. */
    public static TrackedIssue ignored(
            String label, String repository, int number, TrackerAccount account, Instant at) {
        var issue = of(label, repository, number, account, at, null, TrackedStatus.WITHDRAWN);
        issue.finished = true;
        return issue;
    }

    /** There is no room for more work: the issue says that it waits. */
    public void queue() {
        require(TrackedStatus.WAITING);
        queued = true;
    }

    public void start(WorkItemId started, List<WorkItemId> similarWork) {
        require(TrackedStatus.WAITING);
        status = TrackedStatus.STARTED;
        queued = false;
        workItem = Objects.requireNonNull(started);
        similar = List.copyOf(similarWork);
    }

    public void refuse(RefusalReason reason) {
        require(TrackedStatus.WAITING);
        status = TrackedStatus.REFUSED;
        queued = false;
        refusal = Objects.requireNonNull(reason);
    }

    public void withdraw() {
        require(TrackedStatus.WAITING);
        status = TrackedStatus.WITHDRAWN;
        queued = false;
    }

    /** The work has ended and the last comments are there. */
    public void end() {
        require(TrackedStatus.STARTED);
        status = TrackedStatus.ENDED;
        finished = true;
    }

    /** Nothing is left to say about a label that started nothing. */
    public void finish() {
        if (status != TrackedStatus.REFUSED && status != TrackedStatus.WITHDRAWN) {
            throw new IllegalStateException("A " + status + " issue is not finished");
        }
        finished = true;
    }

    /** The tracker refuses comments for good: nothing more is posted. The work goes on. */
    public void silence() {
        silenced = true;
    }

    public boolean isOpen() {
        return status == TrackedStatus.WAITING || status == TrackedStatus.STARTED;
    }

    public Optional<TrackerComment> comment(CommentKind kind, String key) {
        return comments.stream().filter(comment -> comment.kind() == kind && comment.key().equals(key)).findFirst();
    }

    public TrackerComment add(CommentKind kind, String key, String quoted) {
        if (comment(kind, key).isPresent()) {
            throw new IllegalStateException("There is such a comment already");
        }
        var comment = TrackerComment.pending(kind, key, quoted);
        comments.add(comment);
        return comment;
    }

    /** One that was never posted and is not needed any more. */
    public void drop(java.util.UUID comment) {
        comments.removeIf(entry -> entry.id().equals(comment) && !entry.isPosted());
    }

    public void found(java.util.UUID comment, long externalId) {
        of(comment).found(externalId);
    }

    public void sent(java.util.UUID comment, long externalId, String digest) {
        of(comment).sent(externalId, digest);
    }

    public void failed(java.util.UUID comment, Instant now) {
        of(comment).failed(now);
    }

    public void ignoreEdited(java.util.UUID comment, long upTo) {
        of(comment).ignoreEdited(upTo);
    }

    public void answered(java.util.UUID comment) {
        of(comment).answered();
    }

    private TrackerComment of(java.util.UUID id) {
        return comments.stream().filter(comment -> comment.id().equals(id)).findFirst().orElseThrow();
    }

    private void require(TrackedStatus expected) {
        if (status != expected) {
            throw new IllegalStateException("The issue is " + status + ", not " + expected);
        }
    }

    public String label() {
        return label;
    }

    public String repository() {
        return repository;
    }

    public int number() {
        return number;
    }

    public TrackerAccount account() {
        return account;
    }

    public Instant labelledAt() {
        return labelledAt;
    }

    public String user() {
        return user;
    }

    public TrackedStatus status() {
        return status;
    }

    public RefusalReason refusal() {
        return refusal;
    }

    public boolean queued() {
        return queued;
    }

    public WorkItemId workItem() {
        return workItem;
    }

    public List<WorkItemId> similar() {
        return similar;
    }

    public boolean silenced() {
        return silenced;
    }

    public boolean finished() {
        return finished;
    }

    public List<TrackerComment> comments() {
        return List.copyOf(comments);
    }
}
