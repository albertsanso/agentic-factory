package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.UUID;

/**
 * The changes that the run {@code runId} made for a task are part of the change of the work item.
 */
public record TaskMerged(
        UUID mergeId, WorkItemId workItemId, String stage, String task, RunId runId)
        implements DomainEvent {}
