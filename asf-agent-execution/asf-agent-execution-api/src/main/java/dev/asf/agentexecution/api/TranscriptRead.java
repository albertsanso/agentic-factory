package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/** Somebody read the transcript of a run. {@code actor} is the authenticated reader. */
public record TranscriptRead(RunId runId, WorkItemId workItemId, String actor) implements DomainEvent {}
