package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;

/**
 * The work item diagnoses the failed build of {@code commit} of {@code repository}, which is to be read.
 * {@code pullRequest} is null for the base branch. {@code requester} is null when a retry asks again.
 */
public record DiagnosisRequested(
        WorkItemId workItemId, String requester, String repository, Integer pullRequest, String commit)
        implements DomainEvent {}
