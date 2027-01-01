package dev.asf.governance.api;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Optional;

/** What change delivery asks right before it merges, and what others show about automatic merging. */
public interface AutomaticMerges {

    /**
     * Whether the change {@code changeDigest}, which the run {@code runId} delivered, may be merged now. It fails if
     * anything that it rests on cannot be read, and then nothing is merged.
     */
    MergeDecision decide(WorkItemId workItemId, RunId runId, String changeDigest);

    /** Who stopped all automatic merging and when; empty while it runs. */
    Optional<Stop> stop();

    record Stop(String actor, Instant at) {}
}
