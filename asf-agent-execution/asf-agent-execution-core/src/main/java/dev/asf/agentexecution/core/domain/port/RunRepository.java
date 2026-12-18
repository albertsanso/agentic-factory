package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.domain.model.RiskClaim;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Each update loads, changes and stores a run in one transaction, holding a lock on it, and publishes the
 * events that the run recorded in the same transaction.
 */
public interface RunRepository {

    void insertIfAbsent(Run run);

    Optional<Run> find(RunId id);

    Optional<Run> findByTokenHash(String tokenHash);

    /** Returns what {@code change} returns, or false if there is no such run. */
    boolean update(RunId id, Predicate<Run> change);

    /** Updates the oldest run that is queued, or whose lease expired with attempts left. */
    Optional<Run> updateNextClaimable(Instant now, int maxAttempts, Consumer<Run> change);

    /** Updates every run whose lease expired on its last allowed attempt. */
    void updateExhausted(Instant now, int maxAttempts, Consumer<Run> change);

    /** Updates every queued or running run of a work item. */
    void updateUnfinished(WorkItemId workItemId, Consumer<Run> change);

    /** The highest risk claim of the finished runs of a work item, the earliest of those if several are. */
    Optional<RiskClaim> highestRiskClaim(WorkItemId workItemId);

    /**
     * Keeps {@code changes} in the table of imported changes, which release 1 still writes. Does nothing if
     * {@code importId} is known.
     */
    void importChange(WorkItemId workItemId, UUID importId, RunChanges changes);
}
