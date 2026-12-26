package dev.asf.agentexecution.core.domain.event;

import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A replay ended by itself, in place of the events that start workflows. */
public class ReplayEndedEvent extends DomainEvent {

    private final RunId runId;
    private final RunId replayOf;
    private final String outcome;
    private final int attempts;

    private ReplayEndedEvent(RunId runId, RunId replayOf, String outcome, int attempts) {
        super(ZonedDateTime.now(), runId.toString());
        this.runId = runId;
        this.replayOf = replayOf;
        this.outcome = outcome;
        this.attempts = attempts;
    }

    public static ReplayEndedEvent of(RunId runId, RunId replayOf, String outcome, int attempts) {
        return new ReplayEndedEvent(runId, replayOf, outcome, attempts);
    }

    public RunId runId() {
        return runId;
    }

    public RunId replayOf() {
        return replayOf;
    }

    public String outcome() {
        return outcome;
    }

    public int attempts() {
        return attempts;
    }
}
