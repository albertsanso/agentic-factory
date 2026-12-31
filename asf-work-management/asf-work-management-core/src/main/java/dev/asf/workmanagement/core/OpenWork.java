package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import java.time.Instant;

/**
 * A work item that has not ended. {@code title} is the first line of its description, and {@code text} what people
 * wrote about it, without what the factory added for work from a requirement.
 */
public record OpenWork(
        WorkItemId id,
        String title,
        String text,
        WorkItemStatus status,
        String stage,
        WorkflowRef workflow,
        String requester,
        Instant receivedAt) {}
