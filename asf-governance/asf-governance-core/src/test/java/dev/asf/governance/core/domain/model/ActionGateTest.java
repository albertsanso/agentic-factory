package dev.asf.governance.core.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.asf.governance.core.GateRejectedException;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A gate about an action on production. */
class ActionGateTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    private final Gate gate = Gate.open(
            UUID.randomUUID(), new WorkItemId(UUID.randomUUID()), "analyse", new RunId(UUID.randomUUID()), "factory",
            RiskTier.HIGHEST, List.of("on-call"), GateSubject.ACTION, "digest",
            new Evidence(RiskTier.HIGHEST, List.of(), List.of()), NOW);

    @Test
    void onlyThePersonOnCallApprovesTheProposalThatIsShown() {
        assertThrows(
                GateRejectedException.class,
                () -> gate.approve("ann", Set.of("code-owner"), "code-owner", "digest", NOW));
        assertThrows(
                GateRejectedException.class,
                () -> gate.approve("ann", Set.of("on-call"), "on-call", "an earlier digest", NOW));

        gate.approve("ann", Set.of("on-call"), "on-call", "digest", NOW);

        assertEquals(GateStatus.APPROVED, gate.status());
    }

    @Test
    void aRequestForChangesClosesIt() {
        gate.requestChanges("ann", Set.of("on-call"), "on-call", "digest", "Not that", NOW);

        assertEquals(GateStatus.CHANGES_REQUESTED, gate.status());
    }
}
