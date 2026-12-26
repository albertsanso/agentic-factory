package dev.asf.agentexecution.core;

import dev.asf.knowledge.api.ArtifactRecord;
import dev.asf.knowledge.api.ArtifactRejectedException;
import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.knowledge.api.NewArtifact;
import dev.asf.knowledge.api.StoredArtifact;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** An artifact store in memory. A type with an entry in {@code rejections} refuses every artifact with that text. */
public class FakeArtifacts implements ArtifactStore {

    public final Map<UUID, NewArtifact> stored = new LinkedHashMap<>();
    public final Map<String, String> rejections = new LinkedHashMap<>();
    public final List<NewArtifact> attempts = new ArrayList<>();

    /** When an artifact was stored, for those that a test sets; the others at the epoch. */
    public final Map<UUID, Instant> times = new LinkedHashMap<>();

    /** How often content was read: the grant of a tool call must read none. */
    public int contentReads;

    @Override
    public ArtifactRecord store(NewArtifact artifact) {
        attempts.add(artifact);
        var rejection = rejections.get(artifact.type());
        if (rejection != null) {
            throw new ArtifactRejectedException(rejection);
        }
        stored.putIfAbsent(artifact.id(), artifact);
        return record(artifact, 1);
    }

    @Override
    public Optional<StoredArtifact> find(UUID id) {
        contentReads++;
        return Optional.ofNullable(stored.get(id)).map(a -> new StoredArtifact(record(a, 1), a.content()));
    }

    @Override
    public Optional<StoredArtifact> latest(WorkItemId workItemId, String type) {
        contentReads++;
        return of(workItemId, List.of(type)).reduce((_, later) -> later);
    }

    @Override
    public Optional<ArtifactRecord> latestRecord(WorkItemId workItemId, String type) {
        return of(workItemId, List.of(type)).reduce((_, later) -> later).map(StoredArtifact::record);
    }

    @Override
    public List<StoredArtifact> latestPerStage(WorkItemId workItemId, List<String> types) {
        contentReads++;
        var byStage = new LinkedHashMap<String, StoredArtifact>();
        of(workItemId, types).forEach(a -> {
            byStage.remove(a.record().stage());
            byStage.put(a.record().stage(), a);
        });
        return List.copyOf(byStage.values());
    }

    @Override
    public List<StoredArtifact> all(WorkItemId workItemId, List<String> types) {
        contentReads++;
        return of(workItemId, types).toList();
    }

    @Override
    public List<ArtifactRecord> records(WorkItemId workItemId, List<String> types) {
        return of(workItemId, types).map(StoredArtifact::record).toList();
    }

    @Override
    public List<ArtifactRecord> ofRun(RunId runId) {
        return stored.values().stream()
                .filter(a -> runId.equals(a.runId()))
                .map(a -> record(a, 1))
                .toList();
    }

    @Override
    public List<ArtifactRecord> versions(WorkItemId workItemId, String stage, String type) {
        return of(workItemId, List.of(type)).map(StoredArtifact::record).filter(r -> r.stage().equals(stage)).toList();
    }

    private java.util.stream.Stream<StoredArtifact> of(WorkItemId workItemId, List<String> types) {
        return stored.values().stream()
                .filter(a -> a.workItemId().equals(workItemId) && types.contains(a.type()))
                .map(a -> new StoredArtifact(record(a, 1), a.content()));
    }

    private ArtifactRecord record(NewArtifact a, int version) {
        return new ArtifactRecord(
                a.id(),
                a.workItemId(),
                a.stage(),
                a.type(),
                version,
                a.runId(),
                a.attempt(),
                a.schemaVersion(),
                Sha256Hex.of(a.content()),
                a.content().length,
                a.attributes(),
                times.getOrDefault(a.id(), Instant.EPOCH));
    }
}
