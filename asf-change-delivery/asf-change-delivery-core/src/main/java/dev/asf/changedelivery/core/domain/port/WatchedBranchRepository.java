package dev.asf.changedelivery.core.domain.port;

import dev.asf.changedelivery.core.domain.model.WatchedBranch;
import java.util.Optional;

/** Saving also publishes the events that the branch recorded, in the same transaction. */
public interface WatchedBranchRepository {

    Optional<WatchedBranch> find(String repository);

    void save(WatchedBranch branch);

    /** Runs {@code action} alone for this repository, across processes. */
    void exclusively(String repository, Runnable action);
}
