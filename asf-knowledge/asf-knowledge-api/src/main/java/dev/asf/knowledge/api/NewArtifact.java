package dev.asf.knowledge.api;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Map;
import java.util.UUID;

/**
 * An output to store. {@code id} is chosen by the caller: storing the same {@code id} again stores nothing and
 * answers with the artifact that exists. {@code runId} is null and {@code attempt} 0 if no run produced it.
 * {@code attributes} are small facts about the content that readers need without fetching it.
 */
public record NewArtifact(
        UUID id,
        WorkItemId workItemId,
        String stage,
        String type,
        String schemaVersion,
        RunId runId,
        int attempt,
        Map<String, String> attributes,
        byte[] content) {

    public NewArtifact {
        attributes = Map.copyOf(attributes);
    }
}
