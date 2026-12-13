package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.WorkItemId;
import java.util.List;

/**
 * {@code stage} is null until the first stage starts; {@code blockedReason} is set only when blocked.
 * {@code clarifications} are oldest first.
 */
public record WorkItemView(
        WorkItemId id,
        String repository,
        String description,
        WorkItemStatus status,
        String stage,
        String blockedReason,
        List<Clarification> clarifications) {

    /** What a person answered when the work item was blocked for {@code question} in {@code stage}. */
    public record Clarification(String stage, String question, String answer) {}
}
