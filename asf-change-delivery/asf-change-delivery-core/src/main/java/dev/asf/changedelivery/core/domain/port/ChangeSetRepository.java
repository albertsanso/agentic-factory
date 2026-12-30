package dev.asf.changedelivery.core.domain.port;

import dev.asf.changedelivery.core.PullRequestEnd;
import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Every write also publishes the events that the change set recorded, in the same transaction. */
public interface ChangeSetRepository {

    /**
     * Runs {@code work}, which can take long, while no other call of this method for the same work item runs, in
     * this or in another process. The row of the change set is not locked meanwhile, so that a cancel is not held
     * up.
     */
    <T> T exclusively(WorkItemId workItemId, Supplier<T> work);

    Optional<ChangeSet> find(WorkItemId workItemId);

    /** Stores the change set unless its work item has one, and returns the one that is stored. */
    ChangeSet insertIfAbsent(ChangeSet changeSet);

    /** Loads, changes and stores the change set in one transaction, holding a lock on its row. */
    boolean update(WorkItemId workItemId, Consumer<ChangeSet> change);

    /**
     * As {@link #update}, for a change that may not apply: if {@code change} returns false, nothing is kept. If it
     * returns true, {@code alongside} runs in the same transaction, before the change set is stored: if it fails,
     * neither is kept.
     */
    boolean update(WorkItemId workItemId, Predicate<ChangeSet> change, Runnable alongside);

    /**
     * The work item whose pull request was merged with {@code commit}, or for which the factory pushed it. The full
     * SHA, in lower case.
     */
    Optional<WorkItemId> findByCommit(String commit);

    /**
     * The change sets of the repository, by its configured name, that were merged with one of these commits, for which
     * the factory pushed one, or whose pull request has one of these numbers.
     */
    List<ChangeSet> findOf(String repository, Collection<String> commits, Collection<Integer> numbers);

    /** The repositories, by their configured names, for which the factory opened a pull request with this number. */
    List<String> repositoriesWithPullRequest(int number);

    /** How far the pull request of each of these work items came, in one lookup; without those that have none. */
    List<PullRequestEnd> ends(Collection<WorkItemId> workItemIds);

    /** The work items whose pull request is followed: open, being revised, or whose update failed. */
    List<WorkItemId> findFollowed();
}
