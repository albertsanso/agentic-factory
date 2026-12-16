package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;

/**
 * A tool call that waits to run. {@code callId} is null if the caller of the gateway gave none.
 * {@code argumentsSize} is in bytes and {@code argumentsSha256} in hex, both of the arguments as canonical
 * JSON. {@code denialReason} is null unless the gateway denies the call itself. {@code limit} is the number of
 * calls that an attempt of the role may make.
 */
public record ToolCallRequest(
        RunId runId,
        int attempt,
        String callId,
        String tool,
        long argumentsSize,
        String argumentsSha256,
        String denialReason,
        int limit) {}
