package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.UUID;

/**
 * The changes of a task could not be merged, for {@code reason}. A new merge can be requested.
 */
public record TaskMergeFailed(
        UUID mergeId, WorkItemId workItemId, String stage, String task, RunId runId, String reason)
        implements DomainEvent {}
