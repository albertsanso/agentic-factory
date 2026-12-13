package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import java.util.Optional;

/** Used by agent workers to take runs and report back. */
public interface RunQueue {

    /** Takes the next queued run, or one whose worker stopped before finishing it. */
    Optional<ClaimedRun> claim();

    /** Extends the lease. Returns false if the run is finished or another worker has taken it. */
    boolean renew(RunId runId, int attempt);

    /** Has no effect if the run is finished or another worker has taken it. */
    void finish(RunId runId, int attempt, RunResult result);
}
