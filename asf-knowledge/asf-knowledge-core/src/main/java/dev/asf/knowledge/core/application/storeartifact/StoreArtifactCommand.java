package dev.asf.knowledge.core.application.storeartifact;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Stores {@code content} as the next version of its work item, stage and type. Repeating an {@code artifactId} has
 * no effect. {@code runId} may be null.
 */
public class StoreArtifactCommand extends DomainCommand {

    private final UUID artifactId;
    private final WorkItemId workItemId;
    private final String stage;
    private final String type;
    private final String schemaVersion;
    private final RunId runId;
    private final int attempt;
    private final Map<String, String> attributes;
    private final byte[] content;

    public StoreArtifactCommand(
            UUID artifactId,
            WorkItemId workItemId,
            String stage,
            String type,
            String schemaVersion,
            RunId runId,
            int attempt,
            Map<String, String> attributes,
            byte[] content) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.artifactId = artifactId;
        this.workItemId = workItemId;
        this.stage = stage;
        this.type = type;
        this.schemaVersion = schemaVersion;
        this.runId = runId;
        this.attempt = attempt;
        this.attributes = attributes;
        this.content = content;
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

    public String schemaVersion() {
        return schemaVersion;
    }

    public RunId runId() {
        return runId;
    }

    public int attempt() {
        return attempt;
    }

    public Map<String, String> attributes() {
        return attributes;
    }

    public byte[] content() {
        return content;
    }
}
