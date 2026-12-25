package dev.asf.governance.core.domain.port;

import dev.asf.governance.core.WorkEnd;
import dev.asf.governance.core.domain.model.AuditEntry;
import dev.asf.governance.core.domain.model.StoredAuditEntry;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The journal. It can only append and read: there is no update and no delete. */
public interface AuditEntryRepository {

    /** Appends the entry, unless one with its event ID exists. Returns whether it was appended. */
    boolean append(AuditEntry entry);

    /** Oldest first, those after {@code afterSeq} (or all if null), at most {@code limit}. */
    List<StoredAuditEntry> read(WorkItemId workItemId, Long afterSeq, int limit);

    /** All entries of one work item, oldest first. */
    List<StoredAuditEntry> ofWorkItem(WorkItemId workItemId);

    Optional<StoredAuditEntry> findByEventId(java.util.UUID eventId);

    /** The work items that were done or cancelled at or after {@code from} and before {@code until}, oldest first. */
    List<WorkEnd> workEnded(Instant from, Instant until);

    /** How and when each of these work items ended, without those that did not. */
    List<WorkEnd> workEnded(Collection<WorkItemId> workItemIds);

    /** How many rework rounds each of these work items had, without those that had none. */
    Map<WorkItemId, Integer> reworkRounds(Collection<WorkItemId> workItemIds);

    /** When each of them was blocked the last time; one without such an entry is missing. */
    Map<WorkItemId, Instant> lastBlocked(Collection<WorkItemId> workItemIds);
}
