package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ModelUsageRecorded(
        UUID callId,
        RunId runId,
        WorkItemId workItemId,
        String stage,
        String agentRole,
        Instant answeredAt,
        List<ModelCallUsage.Attempt> usages,
        List<ModelCallUsage.Redaction> redactions)
        implements DomainEvent {

    /** An event that was stored before redactions were recorded has none. */
    public ModelUsageRecorded {
        redactions = redactions == null ? List.of() : List.copyOf(redactions);
    }
}
