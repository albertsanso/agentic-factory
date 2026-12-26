package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.domain.model.ReplayRef;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.platform.kernel.RunId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The replays of runs, and when runs were requested, which what a replay is given depends on. */
public interface Replays {

    /**
     * Stores the replay and publishes its events in one transaction. If another replay of the same run is waiting or
     * running, stores nothing and returns that one.
     */
    Optional<RunId> insert(Run replay);

    Optional<RunId> unfinishedOf(RunId repeated);

    /** Oldest first. */
    List<ReplayRef> of(RunId repeated);

    /** Only for a run that exists. */
    Instant requestedAt(RunId runId);

    /** For callers that never meet a replay. */
    Replays NONE = new Replays() {
        @Override
        public Optional<RunId> insert(Run replay) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<RunId> unfinishedOf(RunId repeated) {
            return Optional.empty();
        }

        @Override
        public List<ReplayRef> of(RunId repeated) {
            return List.of();
        }

        @Override
        public Instant requestedAt(RunId runId) {
            throw new UnsupportedOperationException();
        }
    };
}
