package dev.asf.governance.persistence.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.asf.governance.api.GateDecided;
import dev.asf.governance.core.domain.model.Evidence;
import dev.asf.governance.core.domain.model.GateStatus;
import dev.asf.governance.core.domain.model.GateSubject;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.messaging.Outbox;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

class GateRepositoryJpaTest {

    private final GateRepositoryHelper gates = mock(GateRepositoryHelper.class);
    private final GateDecisionRepositoryHelper decisions = mock(GateDecisionRepositoryHelper.class);
    private final Outbox outbox = mock(Outbox.class);
    private final JsonMapper json = new JsonMapper();

    @Test
    void aDecisionSaysWhenItsGateOpened() {
        var row = new GateJPA();
        row.id = UUID.randomUUID();
        row.workItemId = UUID.randomUUID();
        row.stage = "test";
        row.runId = UUID.randomUUID();
        row.requester = "ann";
        row.tier = 2;
        row.requiredRoles = "code-owner";
        row.subject = GateSubject.CHANGE;
        row.changeDigest = "digest";
        row.evidence = json.writeValueAsString(new Evidence(new RiskTier(2), List.of(), List.of()));
        row.openedAt = Instant.parse("2026-12-15T09:30:00Z");
        row.status = GateStatus.OPEN;
        when(gates.findByIdForUpdate(any())).thenReturn(Optional.of(row));

        new GateRepositoryJpa(gates, decisions, json, outbox).update(row.id, gate -> gate.approve(
                "bob", Set.of("code-owner"), "code-owner", "digest", row.openedAt.plusSeconds(3600)));

        var published = ArgumentCaptor.forClass(DomainEvent.class);
        verify(outbox).append(published.capture());
        assertThat(((GateDecided) published.getValue()).openedAt()).isEqualTo(row.openedAt);
    }
}
