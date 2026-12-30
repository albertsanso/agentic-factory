package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.AcceptanceCriterion;
import dev.asf.workmanagement.core.domain.model.ScopeDecision;
import java.util.List;

/** Why one work item was done. {@code requirement} and {@code iteration} are null where there is none. */
public record ReleaseTrace(
        WorkItemId workItemId,
        String description,
        String requester,
        String urgentReason,
        Requirement requirement,
        Iteration iteration) {

    public record Requirement(int number, int version, String title, String slice, List<AcceptanceCriterion> criteria) {}

    public record Iteration(int number, List<ScopeDecision> scopeDecisions) {}
}
