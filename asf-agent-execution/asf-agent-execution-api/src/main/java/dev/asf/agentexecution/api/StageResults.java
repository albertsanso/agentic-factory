package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Optional;

/** Used by governance to judge what the runs of a work item produced. */
public interface StageResults {

    Results of(WorkItemId workItemId);

    /**
     * {@code changes} are those after the last finished stage that had any. {@code reports} holds the latest
     * report of each stage, in the order in which these were written. {@code claim} is the highest that any
     * finished run made.
     */
    record Results(Optional<CodeChange> changes, List<StageOutput> reports, Optional<RiskClaim> claim) {}
}
