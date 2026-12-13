package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.WorkItemId;

/** {@code stage} is null until the first stage starts; {@code blockedReason} is set only when blocked. */
public record WorkItemView(
        WorkItemId id,
        String repository,
        String description,
        WorkItemStatus status,
        String stage,
        String blockedReason) {}
