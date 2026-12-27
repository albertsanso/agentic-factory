package dev.asf.preview.core.domain.port;

import dev.asf.execution.api.EgressRequest;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.preview.core.domain.model.Preview;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/** Every write also publishes the events that the preview recorded, in the same transaction. */
public interface PreviewRepository {

    enum Outcome {
        CREATED,
        /** The work item has a live preview already, also if two ask at once. */
        EXISTS,
        /** As many live previews exist as are allowed, also if several ask at once. */
        LIMIT
    }

    Outcome insert(Preview preview, int limit);

    Optional<Preview> find(UUID id);

    Optional<Preview> findLive(WorkItemId workItemId);

    /** The one that was started last, whatever its state. */
    Optional<Preview> findLatest(WorkItemId workItemId);

    /** Loads, changes and stores in one transaction, holding a lock. Returns false if there is no such preview. */
    boolean update(UUID id, Consumer<Preview> change);

    /**
     * One preview that has something to do, live or with a sandbox to remove, and whose next look is due, claimed
     * until {@code now + lease}; empty if there is none.
     */
    Optional<UUID> claim(Instant now, Duration lease);

    /** Extends the claim on a preview. */
    void renew(UUID id, Instant until);

    /** Ends the claim; the preview is looked at again from {@code next} on. */
    void release(UUID id, Instant next);

    /** The requests that left a sandbox of the preview through its proxy. A request that is recorded is kept once. */
    void recordEgress(UUID id, int generation, List<EgressRequest> requests);
}
