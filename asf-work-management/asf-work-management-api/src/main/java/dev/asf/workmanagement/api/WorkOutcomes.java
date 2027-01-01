package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * Read-only, for figures of other contexts: how given work items ended, by the definitions behind the figures of
 * delivery. It leaves out no project, so whoever asks shows the answer only to those who see every project.
 */
public interface WorkOutcomes {

    /** One for each of these work items, in one lookup in each context that knows a part of it. */
    List<WorkOutcome> of(Collection<WorkItemId> workItemIds);

    enum State {
        /** Not ended, as far as the audit journal knows. */
        OPEN,
        DONE,
        /** People closed its pull request without merging it. */
        CLOSED,
        /** Cancelled in another way. */
        CANCELLED
    }

    enum Acceptance {
        /** People merged its pull request and changed nothing, or a review of the factory's merge found no defect. */
        ACCEPTED,
        /** People asked for changes, committed, closed the pull request or found a defect in what was merged. */
        CHANGED,
        /** Merged, and it is not known whether people committed to the branch. */
        UNKNOWN,
        /** The factory merged it, and nobody has reviewed it. */
        NOT_REVIEWED,
        /** No pull request of it that people merged or closed. */
        NOT_DECIDED
    }

    /** {@code endedAt} is null while it is open. {@code reworkRounds} counts all, whatever caused them. */
    record WorkOutcome(
            WorkItemId workItemId, State state, Instant endedAt, Acceptance acceptance, int reworkRounds) {}
}
