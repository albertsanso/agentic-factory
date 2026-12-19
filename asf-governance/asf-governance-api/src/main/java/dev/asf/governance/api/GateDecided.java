package dev.asf.governance.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.UUID;

/**
 * A gate is approved, or a person asked for changes with {@code comment}, which is otherwise null.
 * {@code runId} is the run that the work item still waits for. {@code openedAt} is when the gate opened, and null
 * in an event that an older release recorded.
 */
public record GateDecided(
        UUID gateId,
        WorkItemId workItemId,
        String stage,
        RunId runId,
        boolean approved,
        String approver,
        String comment,
        Instant openedAt)
        implements DomainEvent {}
