package dev.asf.governance.core;

import dev.asf.governance.core.domain.model.Decision;
import dev.asf.governance.core.domain.model.Evidence;
import dev.asf.governance.core.domain.model.Gate;
import dev.asf.governance.core.domain.model.GateStatus;
import dev.asf.governance.core.domain.model.GateSubject;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A gate by itself, without the work item and without a person who asks. */
public record GateOutline(
        UUID id,
        WorkItemId workItemId,
        String stage,
        GateSubject subject,
        RiskTier tier,
        String changeDigest,
        Instant openedAt,
        GateStatus status,
        List<Decision> decisions,
        int attention,
        boolean needsSignature,
        String action) {

    public static GateOutline of(Gate gate) {
        var attention = (int) gate.evidence().items().stream()
                .filter(item -> item.mark() == Evidence.Mark.ATTENTION)
                .count();
        return new GateOutline(
                gate.id(),
                gate.workItemId(),
                gate.stage(),
                gate.subject(),
                gate.tier(),
                gate.changeDigest(),
                gate.openedAt(),
                gate.status(),
                gate.decisions(),
                attention,
                gate.needsSignature(),
                gate.evidence().items().stream()
                        .filter(item -> item.check() == Evidence.Check.ACTION)
                        .map(item -> item.subject() + ": " + item.detail())
                        .findFirst()
                        .orElse(null));
    }
}
