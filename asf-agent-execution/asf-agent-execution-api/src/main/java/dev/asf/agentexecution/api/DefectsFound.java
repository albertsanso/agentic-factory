package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/** A run checked the work and found it wrong. */
public record DefectsFound(RunId runId, WorkItemId workItemId, String stage, String findings) implements DomainEvent {}
