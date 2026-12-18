package dev.asf.knowledge.persistence.artifact;

import dev.asf.knowledge.core.domain.model.Artifact;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Map;
import java.util.function.Function;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Component
class ArtifactJPAToArtifactMapper implements Function<ArtifactJPA, Artifact> {

    private final JsonMapper json;

    ArtifactJPAToArtifactMapper(JsonMapper json) {
        this.json = json;
    }

    @Override
    public Artifact apply(ArtifactJPA row) {
        return Artifact.createExisting(
                row.id,
                new WorkItemId(row.workItemId),
                row.stage,
                row.type,
                row.version,
                row.runId == null ? null : new RunId(row.runId),
                row.attempt,
                row.schemaVersion,
                row.sha256,
                row.size,
                json.readValue(row.attributes, new TypeReference<Map<String, String>>() {}),
                row.createdAt);
    }
}
