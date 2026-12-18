package dev.asf.knowledge.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

public class ArtifactStoredEvent extends DomainEvent {

    private final UUID artifactId;
    private final WorkItemId workItemId;
    private final String stage;
    private final String type;
    private final int version;
    private final RunId runId;

    private ArtifactStoredEvent(
            UUID artifactId, WorkItemId workItemId, String stage, String type, int version, RunId runId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.artifactId = artifactId;
        this.workItemId = workItemId;
        this.stage = stage;
        this.type = type;
        this.version = version;
        this.runId = runId;
    }

    public static ArtifactStoredEvent of(
            UUID artifactId, WorkItemId workItemId, String stage, String type, int version, RunId runId) {
        return new ArtifactStoredEvent(artifactId, workItemId, stage, type, version, runId);
    }

    public UUID artifactId() {
        return artifactId;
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

    /** Null if no run produced the artifact. */
    public RunId runId() {
        return runId;
    }
}
