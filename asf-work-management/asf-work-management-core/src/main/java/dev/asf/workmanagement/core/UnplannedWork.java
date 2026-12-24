package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;

/** Work that people submitted by itself. {@code urgentReason} says why it could not wait, or is null. */
public record UnplannedWork(
        WorkItemId id, String title, String requester, String urgentReason, WorkItemStatus status) {}
