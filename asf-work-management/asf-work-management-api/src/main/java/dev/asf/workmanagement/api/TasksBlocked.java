package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/** No task runs or can start, and some are blocked: {@code reason} names each. The work item waits for {@code runId}, as in {@link TasksFinished}. */
public record TasksBlocked(WorkItemId workItemId, String stage, RunId runId, String reason) implements DomainEvent {}
