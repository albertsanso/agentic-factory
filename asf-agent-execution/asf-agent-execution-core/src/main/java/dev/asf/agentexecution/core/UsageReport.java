package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentPin;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.RunStatus;
import dev.asf.platform.kernel.RunId;
import java.math.BigDecimal;
import java.util.List;

/**
 * What the model calls of a work item used, in total and per run, oldest run first, and the agent versions that
 * the work item uses.
 */
public record UsageReport(Figures total, List<AgentPin> agents, List<RunUsage> runs) {

    /**
     * {@code costUsd} adds up the known costs; {@code costComplete} is false if an attempt had none.
     * {@code models} are those that attempted a call, in the order in which they first did.
     */
    public record Figures(
            int calls,
            long inputTokens,
            long cacheWriteTokens,
            long cacheReadTokens,
            long outputTokens,
            BigDecimal costUsd,
            boolean costComplete,
            List<String> models) {}

    public record RunUsage(
            RunId runId,
            String stage,
            String agentRole,
            AgentVersionNumber agentVersion,
            RunStatus status,
            int attempts,
            Figures figures,
            String task) {}
}
