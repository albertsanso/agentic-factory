package dev.asf.governance.core;

import dev.asf.governance.core.domain.model.MergeSample;
import dev.asf.governance.core.domain.model.MergeSampleState;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Set;

/**
 * A merge as people read it. {@code decidable} says whether the one who asks can review it now, and {@code reason} why
 * not, in words, or null.
 */
public record MergeSampleDetails(
        WorkItemId workItemId,
        String project,
        String mergeCommit,
        Instant mergedAt,
        MergeSampleState state,
        String decidedBy,
        Instant decidedAt,
        String description,
        boolean decidable,
        String reason) {

    public static MergeSampleDetails of(MergeSample sample, String user, Set<String> roles) {
        var refusal = sample.refusal(user, roles);
        return new MergeSampleDetails(
                sample.workItemId(), sample.project(), sample.mergeCommit(), sample.mergedAt(), sample.state(),
                sample.decidedBy(), sample.decidedAt(), sample.description(), refusal.isEmpty(),
                refusal.map(MergeRejection::message).orElse(null));
    }
}
