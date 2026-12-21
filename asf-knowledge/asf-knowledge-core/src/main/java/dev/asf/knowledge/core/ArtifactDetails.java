package dev.asf.knowledge.core;

import dev.asf.knowledge.core.domain.model.Artifact;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * What a reader is told about an artifact, in place of the aggregate. {@code runId} and {@code attempt} are null and 0
 * if no run produced it; {@code createdAt} is null if it was not loaded from storage.
 */
public record ArtifactDetails(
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

    public static ArtifactDetails of(Artifact artifact) {
        return new ArtifactDetails(
                artifact.id(),
                artifact.workItemId(),
                artifact.stage(),
                artifact.type(),
                artifact.version(),
                artifact.runId(),
                artifact.attempt(),
                artifact.schemaVersion(),
                artifact.sha256(),
                artifact.size(),
                artifact.attributes(),
                artifact.createdAt());
    }
}
