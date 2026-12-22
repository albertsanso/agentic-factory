package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;

/**
 * The work item reviews the pull request {@code pullRequest} of {@code repository}, which is to be imported.
 * {@code requester} is null when a retry asks for the import again.
 */
public record ReviewRequested(WorkItemId workItemId, String requester, String repository, int pullRequest)
        implements DomainEvent {}
