package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import java.time.Instant;

/** A work item in a list. {@code title} is the first line of its description. */
public record WorkItemSummary(
        WorkItemId id,
        String repository,
        String project,
        String title,
        WorkItemStatus status,
        String stage,
        String blockedReason,
        String requester,
        Instant receivedAt) {}
