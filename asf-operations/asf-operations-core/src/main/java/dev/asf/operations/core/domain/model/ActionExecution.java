package dev.asf.operations.core.domain.model;

import java.time.Instant;
import java.util.List;

/**
 * The one start of an agreed action, and what became of it. It is stored as starting before the platform is asked,
 * so that it is never asked twice. {@code recovery} is null until the signals were compared.
 */
public record ActionExecution(
        State state, Instant startedAt, String reason, Recovery recovery, List<SignalResult> signals) {

    public enum State {
        STARTING,
        STARTED,
        FAILED,
        UNKNOWN
    }

    public enum Recovery {
        RECOVERED,
        NOT_RECOVERED,
        UNKNOWN
    }

    public ActionExecution {
        signals = List.copyOf(signals);
    }

    static ActionExecution starting(Instant now) {
        return new ActionExecution(State.STARTING, now, null, null, List.of());
    }

    ActionExecution ended(State to, String why) {
        return new ActionExecution(to, startedAt, why, recovery, signals);
    }

    ActionExecution compared(Recovery found, List<SignalResult> results, String why) {
        return new ActionExecution(state, startedAt, why == null ? reason : why, found, results);
    }
}
