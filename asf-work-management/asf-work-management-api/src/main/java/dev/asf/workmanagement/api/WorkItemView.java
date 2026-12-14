package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.WorkItemId;
import java.util.List;

/**
 * {@code stage} is null until the first stage starts; {@code blockedReason} is set only when blocked.
 * {@code clarifications} are oldest first. {@code reworkRounds} counts the returns to an earlier stage since the
 * start, or since a person last retried or answered.
 */
public record WorkItemView(
        WorkItemId id,
        String repository,
        String description,
        WorkItemStatus status,
        String stage,
        String blockedReason,
        List<Clarification> clarifications,
        int reworkRounds) {

    /** What a person answered when the work item was blocked for {@code question} in {@code stage}. */
    public record Clarification(String stage, String question, String answer) {}
}
