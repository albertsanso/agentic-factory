package dev.asf.issuetracking.core.domain.port;

import dev.asf.issuetracking.core.domain.model.TrackedIssue;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

public interface TrackedIssueRepository {

    /** A label of a repository that the factory looks for. */
    record Look(String repository, String label) {}

    Optional<TrackedIssue> find(String label);

    /** The row of the issue that is waiting or started, if there is one. */
    Optional<TrackedIssue> findOpen(String repository, int number);

    /** Those that are waiting or started. */
    List<TrackedIssue> findOpen(String repository);

    /** Those about which something may still have to be said. */
    List<TrackedIssue> findUnfinished();

    /**
     * Returns false, and stores nothing, if the label has a row already, or the issue has one that is open and this
     * one would be.
     */
    boolean create(TrackedIssue issue);

    /** Loads, changes and stores one in one transaction, holding a lock on it. Does nothing if there is none. */
    void update(String label, Consumer<TrackedIssue> change);

    /** When the factory first looked for this label; {@code now} if this is that time. */
    Instant firstLook(Look look, Instant now);

    /** Forgets when the labels that are not configured any more were first looked for. */
    void forgetFirstLooks(Collection<Look> configured);
}
