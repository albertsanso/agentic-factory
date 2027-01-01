package dev.asf.changedelivery.core.application;

import dev.asf.governance.api.AutomaticMerges;
import dev.asf.governance.api.MergeDecision;
import dev.asf.governance.api.MergeReason;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Optional;

/** No project lets the factory merge. */
enum NoMerges implements AutomaticMerges {
    INSTANCE;

    @Override
    public MergeDecision decide(WorkItemId workItemId, RunId runId, String changeDigest) {
        return new MergeDecision(List.of(new MergeReason("NOT_ALLOWED", "People merge")), 0, "1.0.0");
    }

    @Override
    public Optional<Stop> stop() {
        return Optional.empty();
    }
}
