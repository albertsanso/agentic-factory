package dev.asf.governance.core;

import dev.asf.governance.core.domain.model.ActorSource;
import dev.asf.governance.core.domain.model.StoredAuditEntry;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * What a reader is told about an entry of the journal, in place of the aggregate. {@code workItemId}, {@code runId},
 * {@code actor} and {@code actorSource} may be null.
 */
public record AuditEntryDetails(
        long seq,
        UUID eventId,
        Instant recordedAt,
        String type,
        WorkItemId workItemId,
        RunId runId,
        String actor,
        ActorSource actorSource,
        Map<String, String> detail) {

    public static AuditEntryDetails of(StoredAuditEntry stored) {
        var entry = stored.entry();
        return new AuditEntryDetails(
                stored.seq(),
                entry.eventId(),
                entry.recordedAt(),
                entry.type(),
                entry.workItemId(),
                entry.runId(),
                entry.actor(),
                entry.actorSource(),
                entry.detail());
    }
}
