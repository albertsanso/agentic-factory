package dev.asf.knowledge.persistence.artifact;

import dev.asf.knowledge.core.domain.event.ArtifactStoredEvent;
import dev.asf.knowledge.core.domain.model.Artifact;
import dev.asf.knowledge.core.domain.port.ArtifactContent;
import dev.asf.knowledge.core.domain.port.ArtifactRepository;
import dev.asf.knowledge.api.ArtifactStored;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.albertsanso.commons.event.Event;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class ArtifactRepositoryJpa implements ArtifactRepository {

    private final ArtifactRepositoryHelper helper;
    private final ArtifactJPAToArtifactMapper toDomain;
    private final ArtifactContent contents;
    private final Outbox outbox;
    private final JsonMapper json;

    ArtifactRepositoryJpa(
            ArtifactRepositoryHelper helper,
            ArtifactJPAToArtifactMapper toDomain,
            ArtifactContent contents,
            Outbox outbox,
            JsonMapper json) {
        this.helper = helper;
        this.toDomain = toDomain;
        this.contents = contents;
        this.outbox = outbox;
        this.json = json;
    }

    @Override
    public Optional<Artifact> find(UUID id) {
        return helper.findById(id).map(toDomain);
    }

    @Override
    public int latestVersion(WorkItemId workItemId, String stage, String type) {
        return helper.latestVersion(workItemId.value(), stage, type);
    }

    /** The row, its content and its events are written by one transaction, or by none. */
    @Override
    @Transactional
    public boolean add(Artifact artifact, byte[] content) {
        var inserted = helper.insertIfFree(
                artifact.id(),
                artifact.workItemId().value(),
                artifact.stage(),
                artifact.type(),
                artifact.version(),
                artifact.runId() == null ? null : artifact.runId().value(),
                artifact.attempt(),
                artifact.schemaVersion(),
                artifact.sha256(),
                artifact.size(),
                json.writeValueAsString(artifact.attributes()));
        if (inserted == 0) {
            return false;
        }
        contents.put(artifact.sha256(), content);
        artifact.getEvents().stream().map(ArtifactRepositoryJpa::published).forEach(outbox::append);
        return true;
    }

    @Override
    public Optional<Artifact> latest(WorkItemId workItemId, String type) {
        return helper.findFirstByWorkItemIdAndTypeOrderBySeqDesc(workItemId.value(), type)
                .map(toDomain);
    }

    @Override
    public List<Artifact> latestPerStage(WorkItemId workItemId, List<String> types) {
        return helper.findLatestPerStage(workItemId.value(), types).stream().map(toDomain).toList();
    }

    @Override
    public List<Artifact> all(WorkItemId workItemId, List<String> types) {
        return helper.findByWorkItemIdAndTypeInOrderBySeq(workItemId.value(), types).stream()
                .map(toDomain)
                .toList();
    }

    @Override
    public List<Artifact> ofRun(RunId runId) {
        return helper.findByRunIdOrderBySeq(runId.value()).stream().map(toDomain).toList();
    }

    @Override
    public List<Artifact> versions(WorkItemId workItemId, String stage, String type) {
        return helper.findByWorkItemIdAndStageAndTypeOrderByVersion(workItemId.value(), stage, type).stream()
                .map(toDomain)
                .toList();
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case ArtifactStoredEvent e -> new ArtifactStored(
                    e.artifactId(), e.workItemId(), e.stage(), e.type(), e.version(), e.runId());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
