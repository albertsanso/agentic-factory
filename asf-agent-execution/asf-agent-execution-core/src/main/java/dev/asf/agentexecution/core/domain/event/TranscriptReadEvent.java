package dev.asf.agentexecution.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** Somebody read the transcript of the run. Other contexts see it as {@code TranscriptRead}. */
public class TranscriptReadEvent extends DomainEvent {

    private final RunId runId;
    private final WorkItemId workItemId;
    private final String actor;

    private TranscriptReadEvent(RunId runId, WorkItemId workItemId, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.runId = runId;
        this.workItemId = workItemId;
        this.actor = Objects.requireNonNull(actor, "actor must not be null");
    }

    public static TranscriptReadEvent of(RunId runId, WorkItemId workItemId, String actor) {
        return new TranscriptReadEvent(runId, workItemId, actor);
    }

    public RunId runId() {
        return runId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String actor() {
        return actor;
    }
}
