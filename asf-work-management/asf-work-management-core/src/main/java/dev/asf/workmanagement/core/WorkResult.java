package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.DeliveryFigures.Judgement;
import java.time.Instant;

/** How one work item ended. {@code endedAt} is null while it is open. */
public record WorkResult(
        WorkItemId workItemId, State state, Instant endedAt, Judgement judgement, int reworkRounds) {

    public enum State {
        OPEN,
        DONE,
        /** People closed its pull request, which cancelled it. */
        CLOSED,
        CANCELLED
    }
}
