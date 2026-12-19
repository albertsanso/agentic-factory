package dev.asf.governance.core;

import dev.asf.governance.core.domain.model.Decision;
import dev.asf.governance.core.domain.model.Evidence;
import dev.asf.governance.core.domain.model.Gate;
import dev.asf.governance.core.domain.model.GateStatus;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemView;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A gate as the queries show it, with the work item it belongs to. */
public record GateDetails(
        UUID id,
        WorkItemId workItemId,
        String repository,
        String description,
        String stage,
        RiskTier tier,
        List<String> requiredRoles,
        List<String> missingRoles,
        String changeDigest,
        GateStatus status,
        Instant openedAt,
        Evidence evidence,
        List<Decision> decisions,
        List<String> authors) {

    /** The authors and committers of the commits that people pushed to the change, if any. */
    public GateDetails withAuthors(List<String> authors) {
        return new GateDetails(
                id, workItemId, repository, description, stage, tier, requiredRoles, missingRoles, changeDigest,
                status, openedAt, evidence, decisions, List.copyOf(authors));
    }

    public static GateDetails from(Gate gate, WorkItemView workItem) {
        return new GateDetails(
                gate.id(),
                gate.workItemId(),
                workItem.repository(),
                workItem.description(),
                gate.stage(),
                gate.tier(),
                List.copyOf(gate.requiredRoles()),
                List.copyOf(gate.missingRoles()),
                gate.changeDigest(),
                gate.status(),
                gate.openedAt(),
                gate.evidence(),
                gate.decisions(),
                List.of());
    }
}
