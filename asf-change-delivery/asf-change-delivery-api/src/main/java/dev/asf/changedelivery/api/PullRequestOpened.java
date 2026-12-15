package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/**
 * The pull request of the work item is open, or the change was empty: then {@code number} and {@code url} are
 * null. {@code runId} is the run that the work item waits for.
 */
public record PullRequestOpened(WorkItemId workItemId, RunId runId, Integer number, String url)
        implements DomainEvent {}
