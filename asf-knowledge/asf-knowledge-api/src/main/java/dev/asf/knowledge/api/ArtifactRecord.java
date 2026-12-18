package dev.asf.knowledge.api;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * What is known about a stored artifact, without its content. {@code runId} is null and {@code attempt} 0 for an
 * artifact that no run produced, such as the change of a pull request's branch. {@code schemaVersion} is the version
 * of its type that it was validated against.
 */
public record ArtifactRecord(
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

    public ArtifactRecord {
        attributes = Map.copyOf(attributes);
    }
}
