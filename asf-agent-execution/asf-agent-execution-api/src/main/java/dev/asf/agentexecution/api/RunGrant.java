package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;

/** What a run token stands for. {@code start} holds the changes of the earlier stages, or is null. */
public record RunGrant(
        RunId runId, int attempt, String agentRole, String repository, CodeChange start, boolean workspaceOpened) {}
