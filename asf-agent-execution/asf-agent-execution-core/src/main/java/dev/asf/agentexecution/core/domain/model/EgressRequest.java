package dev.asf.agentexecution.core.domain.model;

import dev.asf.platform.kernel.RunId;
import java.time.Instant;
import java.util.UUID;

/**
 * A request that tried to leave a sandbox through its proxy, as the proxy decided it. {@code toolCallId} is null
 * for a request that no tool call is known to have caused, such as one of a background process.
 */
public record EgressRequest(
        RunId runId,
        int attempt,
        long sequence,
        UUID toolCallId,
        Instant time,
        String host,
        int port,
        String decision,
        String reason) {}
