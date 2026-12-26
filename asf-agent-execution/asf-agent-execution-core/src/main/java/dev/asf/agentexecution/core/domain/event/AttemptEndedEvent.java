package dev.asf.agentexecution.core.domain.event;

import dev.asf.platform.kernel.RunId;
import java.time.Instant;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/**
 * A claim ended: it was replaced by the next attempt, or its run ended or was cancelled. Its sandbox is no
 * longer needed. Not published to other contexts: the repository stores it as a pending removal of a sandbox.
 */
public class AttemptEndedEvent extends DomainEvent {

    private final RunId runId;
    private final int attempt;
    private final Instant endedAt;

    private AttemptEndedEvent(RunId runId, int attempt, Instant endedAt) {
        super(ZonedDateTime.now(), runId.toString());
        this.runId = runId;
        this.attempt = attempt;
        this.endedAt = endedAt;
    }

    public static AttemptEndedEvent of(RunId runId, int attempt, Instant endedAt) {
        return new AttemptEndedEvent(runId, attempt, endedAt);
    }

    public RunId runId() {
        return runId;
    }

    /** When it stopped working: for a claim that was replaced, when its lease ran out. */
    public Instant endedAt() {
        return endedAt;
    }

    /** The attempt that ended. */
    public int attempt() {
        return attempt;
    }
}
