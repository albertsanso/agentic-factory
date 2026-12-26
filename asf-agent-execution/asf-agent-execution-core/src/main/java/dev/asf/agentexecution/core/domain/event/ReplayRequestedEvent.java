package dev.asf.agentexecution.core.domain.event;

import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A person asked for a replay of a run. */
public class ReplayRequestedEvent extends DomainEvent {

    private final RunId runId;
    private final RunId replayOf;
    private final String actor;

    private ReplayRequestedEvent(RunId runId, RunId replayOf, String actor) {
        super(ZonedDateTime.now(), runId.toString());
        this.runId = runId;
        this.replayOf = replayOf;
        this.actor = actor;
    }

    public static ReplayRequestedEvent of(RunId runId, RunId replayOf, String actor) {
        return new ReplayRequestedEvent(runId, replayOf, actor);
    }

    public RunId runId() {
        return runId;
    }

    public RunId replayOf() {
        return replayOf;
    }

    public String actor() {
        return actor;
    }
}
