package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/** A person retried, answered or resumed: {@code stage} is to run with the run {@code runId}. */
public record StageRequested(WorkItemId workItemId, String stage, RunId runId) implements DomainEvent {}
