package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentRule;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.platform.kernel.RunId;
import java.util.List;

/**
 * What a run token stands for. {@code start} holds the changes of the earlier stages, or is null.
 * {@code tools}, {@code callLimit} and {@code rules} are those of the agent version of the run.
 */
public record TokenGrant(
        RunId runId,
        int attempt,
        String agentRole,
        String repository,
        RunChanges start,
        boolean workspaceOpened,
        List<String> tools,
        int callLimit,
        List<AgentRule> rules) {}
