package dev.asf.agentexecution.core.domain.model;

import dev.asf.platform.kernel.RunId;
import java.util.UUID;

/**
 * One attempt of a model call, with its run, as stored. A run without calls has one line in which
 * {@code callId} and {@code usage} are null.
 */
public record UsageLine(
        RunId runId,
        String stage,
        String agentRole,
        AgentVersionNumber agentVersion,
        RunStatus status,
        int attempts,
        UUID callId,
        ModelUsage usage,
        String task) {}
