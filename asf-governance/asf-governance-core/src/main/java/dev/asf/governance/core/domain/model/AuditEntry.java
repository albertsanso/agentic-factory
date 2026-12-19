package dev.asf.governance.core.domain.model;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import org.albertsanso.commons.model.Entity;

/**
 * One line of the journal: what happened, when, to which work item and run, and who did it. It is written once and
 * never changes. {@code detail} holds the fields that the type names, as JSON, and never any content.
 */
public class AuditEntry extends Entity {

    private final UUID eventId;
    private final Instant recordedAt;
    private final String type;
    private final WorkItemId workItemId;
    private final RunId runId;
    private final String actor;
    private final ActorSource actorSource;
    private final Map<String, String> detail;

    private AuditEntry(
            UUID eventId,
            Instant recordedAt,
            String type,
            WorkItemId workItemId,
            RunId runId,
            String actor,
            ActorSource actorSource,
            Map<String, String> detail) {
        this.eventId = Objects.requireNonNull(eventId, "eventId must not be null");
        this.recordedAt = Objects.requireNonNull(recordedAt, "recordedAt must not be null");
        this.type = Objects.requireNonNull(type, "type must not be null");
        if (type.isBlank()) {
            throw new IllegalArgumentException("type must not be blank");
        }
        this.workItemId = workItemId;
        this.runId = runId;
        this.actor = actor;
        this.actorSource = actorSource;
        if (actor != null && actorSource == null) {
            throw new IllegalArgumentException("An actor needs its source");
        }
        this.detail = detail == null ? Map.of() : new TreeMap<>(detail);
    }

    public static AuditEntry record(
            UUID eventId,
            Instant recordedAt,
            String type,
            WorkItemId workItemId,
            RunId runId,
            String actor,
            ActorSource actorSource,
            Map<String, String> detail) {
        return new AuditEntry(eventId, recordedAt, type, workItemId, runId, actor, actorSource, detail);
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

    /** The named fields of the entry, by name. Values are text. */
    public Map<String, String> detail() {
        return detail;
    }
}
