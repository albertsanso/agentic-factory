package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import java.util.List;

/**
 * What a run token stands for. {@code start} holds the changes of the earlier stages, or is null. {@code tools},
 * {@code callLimit} (tool calls of one attempt) and {@code rules} are those of the agent version of the run.
 */
public record RunGrant(
        RunId runId,
        int attempt,
        String agentRole,
        String repository,
        CodeChange start,
        boolean workspaceOpened,
        List<String> tools,
        int callLimit,
        List<ToolRule> rules) {}
