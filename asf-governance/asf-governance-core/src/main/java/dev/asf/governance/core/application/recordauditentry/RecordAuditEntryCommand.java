package dev.asf.governance.core.application.recordauditentry;

import dev.asf.governance.core.domain.model.ActorSource;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Appends one entry to the journal. Repeating it with the same event ID changes nothing. */
public class RecordAuditEntryCommand extends DomainCommand {

    private final UUID eventId;
    private final Instant recordedAt;
    private final String type;
    private final WorkItemId workItemId;
    private final RunId runId;
    private final String actor;
    private final ActorSource actorSource;
    private final Map<String, String> detail;

    public RecordAuditEntryCommand(
            UUID eventId,
            Instant recordedAt,
            String type,
            WorkItemId workItemId,
            RunId runId,
            String actor,
            ActorSource actorSource,
            Map<String, String> detail) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.eventId = eventId;
        this.recordedAt = recordedAt;
        this.type = type;
        this.workItemId = workItemId;
        this.runId = runId;
        this.actor = actor;
        this.actorSource = actorSource;
        this.detail = detail;
    }

    public UUID eventId() {
        return eventId;
    }

    public Instant recordedAt() {
        return recordedAt;
    }

    public String type() {
        return type;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public RunId runId() {
        return runId;
    }

    public String actor() {
        return actor;
    }

    public ActorSource actorSource() {
        return actorSource;
    }

    public Map<String, String> detail() {
        return detail;
    }
}
