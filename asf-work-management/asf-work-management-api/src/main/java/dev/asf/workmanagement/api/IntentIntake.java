package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Work that reaches the factory from somewhere other than its HTTP API, for a user of the factory. Who may do what is
 * checked here, so that no caller can forget it.
 */
public interface IntentIntake {

    /**
     * The label of an issue. {@code label} identifies the setting of it, so that the same one gives the same work item.
     * {@code title} and {@code description} are as the issue has them.
     */
    record IssueIntent(
            String label,
            String user,
            String repository,
            String title,
            String description,
            String url,
            int number,
            String account,
            Instant labelledAt) {}

    enum Refusal {
        /** Unknown user, no access, or an intent that would be refused. */
        NOT_ALLOWED,
        /** The project accepts intents only with a reason why they cannot wait for an iteration. */
        ITERATION_REQUIRED,
        /** Asking again later may work. */
        UNAVAILABLE
    }

    /** Exactly one of the two is null. */
    record Submitted(WorkItemId workItem, Refusal refusal) {}

    enum Answered {
        TAKEN,
        /** The work item does not ask that question any more, or cannot be answered. */
        CLOSED,
        /** The user may not submit intents to the project of the work. */
        NOT_ALLOWED
    }

    Submitted submit(IssueIntent intent);

    /** The work item that the setting of a label started, if it did. */
    Optional<WorkItemId> started(String label);

    /** The open work of the repository that seems to ask for the same, as far as the user may see it. Best first. */
    List<WorkItemId> similar(String user, String repository, String text);

    /** {@code question} is {@link WorkItemView#question} of when it was asked. */
    Answered answer(WorkItemId workItem, String user, String question, String text);
}
