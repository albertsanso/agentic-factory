package dev.asf.operations.core.application.receivealert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.operations.core.InMemoryIncidents;
import dev.asf.operations.core.domain.model.Incident;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.Test;

class ReceiveAlertCommandHandlerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    private final InMemoryIncidents incidents = new InMemoryIncidents();
    private final Map<UUID, Incident> stored = incidents.stored;
    private final ReceiveAlertCommandHandler handler = new ReceiveAlertCommandHandler(
            incidents,
            () -> Set.of("shop"),
            Clock.fixed(NOW, ZoneOffset.UTC));

    private DomainCommandResponse receive(String repository, String fingerprint, boolean resolved) {
        return handler.handle(new ReceiveAlertCommand(
                fingerprint, Map.of("repository", repository, "alertname", "Errors"), Map.of(), NOW, resolved));
    }

    @Test
    void aRepeatedAlertJoinsItsOpenIncident() {
        var first = receive("shop", "a", false);
        var second = receive("shop", "a", false);

        assertEquals(first.getResponse(), second.getResponse());
        assertEquals(1, stored.size());
        var incident = stored.values().iterator().next();
        assertEquals(2, incident.received());
        assertEquals(1, incident.alerts().size());
    }

    @Test
    void anotherFingerprintOpensAnotherIncident() {
        receive("shop", "a", false);
        receive("shop", "b", false);

        assertEquals(2, stored.size());
    }

    @Test
    void anUnknownRepositoryIsRefusedWithTheReason() {
        var response = receive("other", "a", false);

        assertFalse(response.isSuccess());
        assertTrue(((String) response.getResponse()).contains("not configured"));
        assertTrue(stored.isEmpty());
    }

    @Test
    void aResolvedAlertMarksItsIncidentAndOpensNone() {
        var nothing = receive("shop", "a", true);
        assertTrue(nothing.isSuccess());
        assertNull(nothing.getResponse());
        assertTrue(stored.isEmpty());

        receive("shop", "a", false);
        receive("shop", "a", true);

        var incident = stored.values().iterator().next();
        assertNotNull(incident.alerts().getFirst().resolvedAt());
        assertEquals("OPEN", incident.state().name());
    }

    @Test
    void anAlertWithoutFingerprintIsToldApartByItsLabels() {
        receive("shop", null, false);
        receive("shop", null, false);

        assertEquals(1, stored.size());
    }
}
