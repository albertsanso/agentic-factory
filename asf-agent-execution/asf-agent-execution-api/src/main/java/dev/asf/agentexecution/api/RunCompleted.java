package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

public record RunCompleted(RunId runId, WorkItemId workItemId, String stage) implements DomainEvent {}
