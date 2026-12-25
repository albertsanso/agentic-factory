package dev.asf.governance.core.application.recordauditentry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.governance.core.domain.model.ActorSource;
import dev.asf.governance.core.domain.model.AuditEntry;
import dev.asf.governance.core.domain.model.StoredAuditEntry;
import dev.asf.governance.core.domain.port.AuditEntryRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecordAuditEntryCommandHandlerTest {

    private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");

    private final Journal journal = new Journal();
    private final RecordAuditEntryCommandHandler handler = new RecordAuditEntryCommandHandler(journal);

    @Test
    void anEntryIsAppended() {
        var response = handler.handle(command(UUID.randomUUID(), "IntentReceived", NOW));

        assertTrue(response.isSuccess());
        assertEquals(1, journal.entries.size());
        assertEquals("IntentReceived", journal.entries.getFirst().type());
    }

    @Test
    void theSameEventIsRecordedOnce() {
        var id = UUID.randomUUID();
        handler.handle(command(id, "IntentReceived", NOW));
        handler.handle(command(id, "IntentReceived", NOW));

        assertEquals(1, journal.entries.size());
    }

    @Test
    void anEntryNeedsATypeATimeAndAnEventId() {
        assertThrows(NullPointerException.class, () -> handler.handle(command(UUID.randomUUID(), null, NOW)));
        assertThrows(IllegalArgumentException.class, () -> handler.handle(command(UUID.randomUUID(), " ", NOW)));
        assertThrows(NullPointerException.class, () -> handler.handle(command(UUID.randomUUID(), "IntentReceived", null)));
        assertThrows(NullPointerException.class, () -> handler.handle(command(null, "IntentReceived", NOW)));
        assertTrue(journal.entries.isEmpty());
    }

    @Test
    void anActorNeedsItsSource() {
        var command = new RecordAuditEntryCommand(
                UUID.randomUUID(), NOW, "GateDecided", null, null, "ann", null, Map.of());

        assertThrows(IllegalArgumentException.class, () -> handler.handle(command));
    }

    private static RecordAuditEntryCommand command(UUID eventId, String type, Instant at) {
        return new RecordAuditEntryCommand(eventId, at, type, null, null, "ann", ActorSource.API, Map.of());
    }

    private static class Journal implements AuditEntryRepository {

        final List<AuditEntry> entries = new ArrayList<>();
        private final Set<UUID> ids = new HashSet<>();

        @Override
        public boolean append(AuditEntry entry) {
            if (!ids.add(entry.eventId())) {
                return false;
            }
            entries.add(entry);
            return true;
        }

        @Override
        public List<StoredAuditEntry> read(WorkItemId workItemId, Long afterSeq, int limit) {
            return List.of();
        }

        @Override
        public List<StoredAuditEntry> ofWorkItem(WorkItemId workItemId) {
            return List.of();
        }

        @Override
        public java.util.List<dev.asf.governance.core.WorkEnd> workEnded(java.util.Collection<WorkItemId> workItemIds) {
            throw new UnsupportedOperationException();
        }

        @Override
        public java.util.Map<WorkItemId, Integer> reworkRounds(java.util.Collection<WorkItemId> workItemIds) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<dev.asf.governance.core.WorkEnd> workEnded(Instant from, Instant until) {
            return List.of();
        }

        @Override
        public Map<WorkItemId, Instant> lastBlocked(java.util.Collection<WorkItemId> workItemIds) {
            return Map.of();
        }

        @Override
        public Optional<StoredAuditEntry> findByEventId(UUID eventId) {
            return Optional.empty();
        }
    }
}
