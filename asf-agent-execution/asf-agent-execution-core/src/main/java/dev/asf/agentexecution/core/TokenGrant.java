package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.model.RunChanges;
import dev.asf.platform.kernel.RunId;

/** What a run token stands for. {@code start} holds the changes of the earlier stages, or is null. */
public record TokenGrant(
        RunId runId, int attempt, String agentRole, String repository, RunChanges start, boolean workspaceOpened) {}
