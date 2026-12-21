package dev.asf.quality.core.domain.port;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.core.domain.model.Verification;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The verifications. A change runs in one transaction with the storing of the aggregate and of the events that it
 * recorded; what the change stores through other contexts joins it.
 */
public interface VerificationRepository {

    /** Stores a new verification; one with a stored ID is left alone. */
    void insertIfAbsent(Verification verification);

    Optional<Verification> find(UUID id);

    /** In the order in which they were requested. */
    List<Verification> findByWorkItem(WorkItemId workItemId);

    /** @return whether there is a verification with this ID */
    boolean update(UUID id, Consumer<Verification> change);

    /** Applies the change to the oldest verification that is claimable, which no other caller then gets. */
    Optional<Verification> updateNextClaimable(Instant now, Consumer<Verification> change);

    /** Applies the change to every verification of the work item that has not ended. */
    void updateUnfinished(WorkItemId workItemId, Consumer<Verification> change);
}
