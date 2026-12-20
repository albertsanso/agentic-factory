package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * {@code contentSha256} is the SHA-256 of the content that was recorded, in hexadecimal, so that it can be proven
 * after the content is deleted. It is null when the call came without content, and in events from before it existed.
 */
public record ModelUsageRecorded(
        UUID callId,
        RunId runId,
        WorkItemId workItemId,
        String stage,
        String agentRole,
        Instant answeredAt,
        List<ModelCallUsage.Attempt> usages,
        List<ModelCallUsage.Redaction> redactions,
        String contentSha256)
        implements DomainEvent {

    /** An event that was stored before redactions were recorded has none. */
    public ModelUsageRecorded {
        redactions = redactions == null ? List.of() : List.copyOf(redactions);
    }
}
