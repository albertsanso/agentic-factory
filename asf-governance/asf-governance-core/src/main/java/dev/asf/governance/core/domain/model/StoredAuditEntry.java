package dev.asf.governance.core.domain.model;

import java.util.Objects;

/** An entry as the journal holds it: with the position that it was written at. */
public record StoredAuditEntry(long seq, AuditEntry entry) {

    public StoredAuditEntry {
        Objects.requireNonNull(entry, "entry must not be null");
    }
}
