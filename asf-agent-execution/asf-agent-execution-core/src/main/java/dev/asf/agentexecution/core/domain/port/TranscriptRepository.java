package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.Transcript;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;

/** The content of model calls, which is written with the call (see {@link ModelCallRepository}). */
public interface TranscriptRepository {

    /** The attempts of the run with the content of the work items that did not end at or before {@code cutoff}. */
    Transcript transcript(RunId runId, Instant cutoff);

    /** Keeps the first time if the work item ended before. */
    void markEnded(WorkItemId workItemId, Instant endedAt);

    /** Deletes up to {@code limit} entries of work items that ended at or before {@code cutoff}. */
    int deleteEndedUntil(Instant cutoff, int limit);
}
