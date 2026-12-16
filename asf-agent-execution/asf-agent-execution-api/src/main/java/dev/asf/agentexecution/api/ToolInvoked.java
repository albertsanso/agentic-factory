package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import java.time.Instant;
import java.util.UUID;

/**
 * A tool call that was denied or has ended, without the content of its arguments or result. {@code callId} is
 * null if the caller gave none, {@code reason} unless it was denied. A denied call has no outcome, duration or
 * result; {@code durationMillis} is also null for an unknown outcome, and the result for one that is unknown or
 * broke.
 */
public record ToolInvoked(
        UUID toolCallId,
        RunId runId,
        int attempt,
        String callId,
        String tool,
        Instant admittedAt,
        Decision decision,
        String reason,
        long argumentsSize,
        String argumentsSha256,
        Outcome outcome,
        Long durationMillis,
        Long resultSize,
        String resultSha256)
        implements DomainEvent {

    public enum Decision {
        ALLOWED,
        DENIED
    }

    public enum Outcome {
        OK,
        ERROR,
        BROKE,
        UNKNOWN
    }
}
