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
        List<ModelCallUsage.Attempt> usages)
        implements DomainEvent {}
