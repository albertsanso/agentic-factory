package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/** {@code agentRole} and {@code agentVersion} are null in events from before they were named. */
public record RunStarted(
        RunId runId, WorkItemId workItemId, String stage, int attempt, String agentRole, String agentVersion)
        implements DomainEvent {}
