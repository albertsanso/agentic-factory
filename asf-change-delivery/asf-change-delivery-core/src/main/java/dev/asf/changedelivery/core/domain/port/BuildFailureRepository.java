package dev.asf.changedelivery.core.domain.port;

import dev.asf.changedelivery.core.domain.model.BuildFailure;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/** Every write also publishes the events that the failure recorded, in the same transaction. */
public interface BuildFailureRepository {

    Optional<BuildFailure> find(String github, String commit);

    /**
     * Stores a new failure unless the commit has one: then nothing is stored and the answer is false. Two calls at
     * the same time cannot both store one.
     */
    boolean insert(BuildFailure failure);

    /**
     * Loads, changes and stores the failure in one transaction, holding a lock on its row. Nothing is kept if
     * {@code change} returns false.
     */
    boolean update(String github, String commit, Predicate<BuildFailure> change);

    /** The newest failures of the repository, at most {@code limit}. */
    List<BuildFailure> latest(String github, int limit);

    /** The failures of those commits, newest first. */
    List<BuildFailure> findByCommits(String github, Collection<String> commits);

    /** Removes what was found before {@code cutoff}, except for commits that are still followed or watched. */
    int removeFoundBefore(Instant cutoff);
}
