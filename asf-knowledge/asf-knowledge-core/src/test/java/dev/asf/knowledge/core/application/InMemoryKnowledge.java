package dev.asf.knowledge.core.application;

import dev.asf.knowledge.core.domain.model.Artifact;
import dev.asf.knowledge.core.domain.model.ArtifactType;
import dev.asf.knowledge.core.domain.port.ArtifactContent;
import dev.asf.knowledge.core.domain.port.ArtifactRepository;
import dev.asf.knowledge.core.domain.port.ArtifactTypeRepository;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/** The three ports of the knowledge context, in memory. Content is stored once per hash. */
public class InMemoryKnowledge implements ArtifactRepository, ArtifactContent, ArtifactTypeRepository {

    public final List<Artifact> artifacts = new ArrayList<>();
    public final Map<String, byte[]> contents = new LinkedHashMap<>();
    public final Map<String, ArtifactType> types = new HashMap<>();
    /** The events that stored artifacts announced. */
    public final List<Object> events = new ArrayList<>();

    @Override
    public Optional<Artifact> find(UUID id) {
        return artifacts.stream().filter(a -> a.id().equals(id)).findFirst();
    }

    @Override
    public int latestVersion(WorkItemId workItemId, String stage, String type) {
        return versions(workItemId, stage, type).stream().mapToInt(Artifact::version).max().orElse(0);
    }

    @Override
    public boolean add(Artifact artifact, byte[] content) {
        var taken = artifacts.stream()
                .anyMatch(a -> a.id().equals(artifact.id())
                        || (a.workItemId().equals(artifact.workItemId())
                                && a.stage().equals(artifact.stage())
                                && a.type().equals(artifact.type())
                                && a.version() == artifact.version()));
        if (taken) {
            return false;
        }
        put(artifact.sha256(), content);
        events.addAll(artifact.getEvents());
        artifacts.add(Artifact.createExisting(
                artifact.id(), artifact.workItemId(), artifact.stage(), artifact.type(), artifact.version(),
                artifact.runId(), artifact.attempt(), artifact.schemaVersion(), artifact.sha256(), artifact.size(),
                artifact.attributes(), Instant.EPOCH.plusSeconds(artifacts.size())));
        return true;
    }

    @Override
    public Optional<Artifact> latest(WorkItemId workItemId, String type) {
        return of(workItemId, type).reduce((_, later) -> later);
    }

    @Override
    public List<Artifact> latestPerStage(WorkItemId workItemId, List<String> types) {
        var byStage = new LinkedHashMap<String, Artifact>();
        artifacts.stream().filter(a -> a.workItemId().equals(workItemId) && types.contains(a.type())).forEach(a -> {
            byStage.remove(a.stage());
            byStage.put(a.stage(), a);
        });
        return List.copyOf(byStage.values());
    }

    @Override
    public List<Artifact> all(WorkItemId workItemId, List<String> types) {
        return artifacts.stream()
                .filter(a -> a.workItemId().equals(workItemId) && types.contains(a.type()))
                .toList();
    }

    @Override
    public List<Artifact> ofRun(RunId runId) {
        return artifacts.stream().filter(a -> runId.equals(a.runId())).toList();
    }

    @Override
    public List<Artifact> versions(WorkItemId workItemId, String stage, String type) {
        return of(workItemId, type).filter(a -> a.stage().equals(stage)).toList();
    }

    private Stream<Artifact> of(WorkItemId workItemId, String type) {
        return artifacts.stream().filter(a -> a.workItemId().equals(workItemId) && a.type().equals(type));
    }

    @Override
    public void put(String sha256, byte[] content) {
        contents.putIfAbsent(sha256, content);
    }

    @Override
    public Optional<byte[]> get(String sha256) {
        return Optional.ofNullable(contents.get(sha256));
    }

    @Override
    public Optional<ArtifactType> find(String type, String version) {
        return Optional.ofNullable(types.get(type + "@" + version));
    }

    @Override
    public void insertIfAbsent(ArtifactType type) {
        types.putIfAbsent(type.type() + "@" + type.version(), type);
    }
}
