package dev.asf.issuetracking.core.domain.port;

import dev.asf.issuetracking.core.domain.model.TrackedRepository;
import dev.asf.issuetracking.core.domain.model.TrackerAccount;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Issues, their labels and comments. Every method can throw {@code TrackerUnavailable} and {@code TrackerRefused}.
 */
public interface IssueTracker {

    /** An open issue with the label; {@code updatedAt} changes whenever something of the issue does. */
    record ListedIssue(int number, Instant updatedAt) {}

    /** The latest setting of the label. {@code id} identifies it. */
    record Label(String id, TrackerAccount by, Instant at) {}

    /**
     * {@code changedAt} is when the title or the description was last changed, or null if they never were.
     * {@code label} is null if the label was never set.
     */
    record Issue(
            int number,
            String url,
            String title,
            String description,
            Instant changedAt,
            Label label,
            boolean open,
            boolean labelled) {}

    /** {@code own} says that the factory wrote it. */
    record IssueComment(long id, TrackerAccount author, String body, boolean edited, boolean own) {}

    List<ListedIssue> labelled(TrackedRepository repository);

    /** As it was when it was listed like this; empty if it is gone. */
    Optional<Issue> read(TrackedRepository repository, ListedIssue issue);

    /** As it is now. */
    Optional<Issue> readNow(TrackedRepository repository, int number);

    /** Oldest first, those after the comment {@code after}. */
    List<IssueComment> commentsAfter(TrackedRepository repository, int number, long after);

    /** Returns the ID of the comment. */
    long post(TrackedRepository repository, int number, String body);

    void edit(TrackedRepository repository, int number, long comment, String body);

    /** The comment of the factory that holds {@code marker}. */
    Optional<Long> findOwn(TrackedRepository repository, int number, String marker);
}
