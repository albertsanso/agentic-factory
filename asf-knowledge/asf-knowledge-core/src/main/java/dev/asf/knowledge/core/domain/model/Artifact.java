package dev.asf.knowledge.core.domain.model;

import dev.asf.knowledge.core.domain.event.ArtifactStoredEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: one output of a run, or of delivery, as one version of its work item, stage and type. It never
 * changes. The content is kept apart, under {@code sha256}.
 */
public class Artifact extends Entity {

    private final UUID id;
    private final WorkItemId workItemId;
    private final String stage;
    private final String type;
    private final int version;
    private final RunId runId;
    private final int attempt;
    private final String schemaVersion;
    private final String sha256;
    private final long size;
    private final Map<String, String> attributes;
    private final Instant createdAt;

    private Artifact(
            UUID id,
            WorkItemId workItemId,
            String stage,
            String type,
            int version,
            RunId runId,
            int attempt,
            String schemaVersion,
            String sha256,
            long size,
            Map<String, String> attributes,
            Instant createdAt) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.workItemId = Objects.requireNonNull(workItemId, "workItemId must not be null");
        this.stage = Objects.requireNonNull(stage, "stage must not be null");
        this.type = Objects.requireNonNull(type, "type must not be null");
        if (version < 1) {
            throw new IllegalArgumentException("A version starts at 1: " + version);
        }
        this.version = version;
        this.runId = runId;
        this.attempt = attempt;
        this.schemaVersion = Objects.requireNonNull(schemaVersion, "schemaVersion must not be null");
        this.sha256 = Objects.requireNonNull(sha256, "sha256 must not be null");
        if (size < 0) {
            throw new IllegalArgumentException("A size cannot be negative: " + size);
        }
        this.size = size;
        this.attributes = Map.copyOf(attributes);
        this.createdAt = createdAt;
    }

    /** A new artifact, announced by an event. {@code runId} may be null. */
    public static Artifact store(
            UUID id,
            WorkItemId workItemId,
            String stage,
            String type,
            int version,
            RunId runId,
            int attempt,
            String schemaVersion,
            String sha256,
            long size,
            Map<String, String> attributes) {
        var artifact = new Artifact(
                id, workItemId, stage, type, version, runId, attempt, schemaVersion, sha256, size, attributes, null);
        artifact.publishEvent(ArtifactStoredEvent.of(id, workItemId, stage, type, version, runId));
        return artifact;
    }

    /** An artifact loaded from storage: no events. */
    public static Artifact createExisting(
            UUID id,
            WorkItemId workItemId,
            String stage,
            String type,
            int version,
            RunId runId,
            int attempt,
            String schemaVersion,
            String sha256,
            long size,
            Map<String, String> attributes,
            Instant createdAt) {
        return new Artifact(
                id, workItemId, stage, type, version, runId, attempt, schemaVersion, sha256, size, attributes,
                createdAt);
    }

    public UUID id() {
        return id;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }

    public String type() {
        return type;
    }

    public int version() {
        return version;
    }

    /** Null if no run produced it. */
    public RunId runId() {
        return runId;
    }

    /** 0 if no run produced it. */
    public int attempt() {
        return attempt;
    }

    public String schemaVersion() {
        return schemaVersion;
    }

    public String sha256() {
        return sha256;
    }

    public long size() {
        return size;
    }

    public Map<String, String> attributes() {
        return attributes;
    }

    /** Set by storage, so null for an artifact that was not loaded from it. */
    public Instant createdAt() {
        return createdAt;
    }
}
