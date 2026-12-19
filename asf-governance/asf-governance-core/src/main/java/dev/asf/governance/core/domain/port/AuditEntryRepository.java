package dev.asf.governance.core.domain.port;

import dev.asf.governance.core.domain.model.AuditEntry;
import dev.asf.governance.core.domain.model.StoredAuditEntry;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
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
}
