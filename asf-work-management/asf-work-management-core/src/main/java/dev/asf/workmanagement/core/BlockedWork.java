package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.WorkItemAction;
import java.time.Instant;
import java.util.Set;

/** A blocked work item. {@code actions} is what its state allows a person to do. */
public record BlockedWork(
        WorkItemId id,
        String title,
        String project,
        String repository,
        String stage,
        String reason,
        Instant receivedAt,
        Set<WorkItemAction> actions) {}
