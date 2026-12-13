package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

public record RunStarted(RunId runId, WorkItemId workItemId, String stage, int attempt) implements DomainEvent {}
