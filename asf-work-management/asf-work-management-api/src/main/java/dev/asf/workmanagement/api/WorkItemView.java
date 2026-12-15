package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import java.util.List;

/**
 * {@code stage} is null until the first stage starts; {@code blockedReason} is set only when blocked.
 * {@code clarifications} are oldest first. {@code reworkRounds} counts the returns to an earlier stage since the
 * start, or since a person last retried, answered or asked for changes. {@code workflow} is the version that the work
 * item follows, {@code requester} who submitted its intent, and {@code delivering} whether it is, or was when it was
 * blocked, in delivery: a retry then delivers again and runs no agent.
 */
public record WorkItemView(
        WorkItemId id,
        String repository,
        String description,
        WorkItemStatus status,
        String stage,
        String blockedReason,
        List<Clarification> clarifications,
        int reworkRounds,
        WorkflowRef workflow,
        String requester,
        boolean delivering) {

    /**
     * What a person answered when the work item was blocked for {@code question} in {@code stage}; or, if
     * {@code requestedChange}, what a reviewer asked to change at the gate after {@code stage}, with an empty
     * question.
     */
    public record Clarification(String stage, String question, String answer, boolean requestedChange) {

        public Clarification(String stage, String question, String answer) {
            this(stage, question, answer, false);
        }
    }
}
