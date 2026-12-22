package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/**
 * The review is on the pull request: the work is done. {@code runId} is the run that the work item waits for, and
 * {@code commit} the one that was reviewed.
 */
public record ReviewPosted(WorkItemId workItemId, RunId runId, int number, String url, String commit)
        implements DomainEvent {}
