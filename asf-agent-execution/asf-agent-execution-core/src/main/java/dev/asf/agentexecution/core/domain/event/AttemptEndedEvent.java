package dev.asf.agentexecution.core.domain.event;

import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/**
 * A claim ended: it was replaced by the next attempt, or its run ended or was cancelled. Its sandbox is no
 * longer needed. Not published to other contexts: the repository stores it as a pending removal of a sandbox.
 */
public class AttemptEndedEvent extends DomainEvent {

    private final RunId runId;
    private final int attempt;

    private AttemptEndedEvent(RunId runId, int attempt) {
        super(ZonedDateTime.now(), runId.toString());
        this.runId = runId;
        this.attempt = attempt;
    }

    public static AttemptEndedEvent of(RunId runId, int attempt) {
        return new AttemptEndedEvent(runId, attempt);
    }

    public RunId runId() {
        return runId;
    }

    /** The attempt that ended. */
    public int attempt() {
        return attempt;
    }
}
