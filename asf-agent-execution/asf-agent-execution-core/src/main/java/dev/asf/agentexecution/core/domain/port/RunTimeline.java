package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.domain.model.AttemptOutcome;
import dev.asf.agentexecution.core.domain.model.Run;
import java.time.Instant;
import java.util.function.Supplier;

/**
 * Where the time of runs goes, for whoever traces them. Told after the change of the run is stored, once for
 * each change. None of it is the record of a run, so an implementation must not fail.
 */
public interface RunTimeline {

    /** Keeps nothing. */
    RunTimeline NONE = new RunTimeline() {

        @Override
        public void attemptEnded(Run run, int attempt, Instant start, Instant end, AttemptOutcome outcome) {}

        @Override
        public void runEnded(Run run, Instant end) {}

        @Override
        public <T> T inAttempt(Run run, Step step, Supplier<T> work) {
            return work.get();
        }
    };

    /** What the control plane does for a running attempt, and calls other processes for. */
    enum Step {
        CLAIM,
        REPORT
    }

    /** {@code start} is when it was claimed, which is unknown for an attempt from before this was stored. */
    void attemptEnded(Run run, int attempt, Instant start, Instant end, AttemptOutcome outcome);

    /** The run has its final status. */
    void runEnded(Run run, Instant end);

    /** Does the work for the current attempt of the run, so that it can be told apart from other work. */
    <T> T inAttempt(Run run, Step step, Supplier<T> work);
}
