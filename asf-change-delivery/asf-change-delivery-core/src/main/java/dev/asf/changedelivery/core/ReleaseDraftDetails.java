package dev.asf.changedelivery.core;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A draft of notes as people see it, with the work items of the release that it does not mention. {@code text} is what
 * an agent wrote.
 */
public record ReleaseDraftDetails(
        UUID id,
        String status,
        String requestedBy,
        Instant requestedAt,
        String text,
        List<WorkItemId> notMentioned,
        String failure) {}
