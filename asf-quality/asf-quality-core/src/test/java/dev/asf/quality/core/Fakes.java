package dev.asf.quality.core;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.knowledge.api.ArtifactRecord;
import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.knowledge.api.NewArtifact;
import dev.asf.knowledge.api.StoredArtifact;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.quality.core.domain.event.StageVerifiedEvent;
import dev.asf.quality.core.domain.model.AcceptedFinding;
import dev.asf.quality.core.domain.model.Verification;
import dev.asf.quality.core.domain.model.VerificationStatus;
import dev.asf.quality.core.domain.port.AcceptedFindingRepository;
import dev.asf.quality.core.domain.port.VerificationRepository;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/** What the verifications use of other contexts and storage, in memory. */
public final class Fakes {

    public static final String REQUESTER = "rita";

    private Fakes() {}

    public static class Verifications implements VerificationRepository {

        public final Map<UUID, Verification> stored = new LinkedHashMap<>();
        public final List<StageVerifiedEvent> published = new ArrayList<>();

        @Override
        public void insertIfAbsent(Verification verification) {
            stored.putIfAbsent(verification.id(), verification);
        }

        @Override
        public Optional<Verification> find(UUID id) {
            return Optional.ofNullable(stored.get(id));
        }

        @Override
        public List<Verification> findByWorkItem(WorkItemId workItemId) {
            return stored.values().stream()
                    .filter(v -> v.workItemId().equals(workItemId))
                    .sorted(Comparator.comparing(Verification::requestedAt))
                    .toList();
        }

        @Override
        public boolean update(UUID id, Consumer<Verification> change) {
            var verification = stored.get(id);
            if (verification == null) {
                return false;
            }
            apply(verification, change);
            return true;
        }

        @Override
        public Optional<Verification> updateNextClaimable(Instant now, Consumer<Verification> change) {
            var next = stored.values().stream().filter(v -> v.claimable(now)).findFirst();
            next.ifPresent(v -> apply(v, change));
            return next;
        }

        @Override
        public void updateUnfinished(WorkItemId workItemId, Consumer<Verification> change) {
            findByWorkItem(workItemId).stream()
                    .filter(v -> v.status() == VerificationStatus.PENDING || v.status() == VerificationStatus.RUNNING)
                    .forEach(v -> apply(v, change));
        }

        private void apply(Verification verification, Consumer<Verification> change) {
            var before = verification.getEvents().size();
            change.accept(verification);
            verification.getEvents().stream()
                    .skip(before)
                    .forEach(event -> published.add((StageVerifiedEvent) event));
        }
    }

    public static class Artifacts implements ArtifactStore {

        public final Map<UUID, NewArtifact> stored = new LinkedHashMap<>();

        /** The report that a run stored, as agent execution does. */
        public void report(WorkItemId workItemId, String stage, RunId run, String json) {
            store(new NewArtifact(
                    UUID.randomUUID(), workItemId, stage, "report", "2.0.0", run, 1, Map.of(), json.getBytes()));
        }

        @Override
        public ArtifactRecord store(NewArtifact artifact) {
            stored.putIfAbsent(artifact.id(), artifact);
            return record(artifact);
        }

        @Override
        public Optional<StoredArtifact> find(UUID id) {
            return Optional.ofNullable(stored.get(id)).map(Artifacts::artifact);
        }

        @Override
        public List<StoredArtifact> latestPerStage(WorkItemId workItemId, List<String> types) {
            var byStage = new LinkedHashMap<String, StoredArtifact>();
            stored.values().stream()
                    .filter(a -> a.workItemId().equals(workItemId) && types.contains(a.type()))
                    .forEach(a -> byStage.put(a.stage(), artifact(a)));
            return List.copyOf(byStage.values());
        }

        @Override
        public Optional<StoredArtifact> latest(WorkItemId workItemId, String type) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ArtifactRecord> latestRecord(WorkItemId workItemId, String type) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<StoredArtifact> all(WorkItemId workItemId, List<String> types) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ArtifactRecord> records(WorkItemId workItemId, List<String> types) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ArtifactRecord> ofRun(RunId runId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ArtifactRecord> versions(WorkItemId workItemId, String stage, String type) {
            throw new UnsupportedOperationException();
        }

        private static StoredArtifact artifact(NewArtifact a) {
            return new StoredArtifact(record(a), a.content());
        }

        private static ArtifactRecord record(NewArtifact a) {
            return new ArtifactRecord(
                    a.id(), a.workItemId(), a.stage(), a.type(), 1, a.runId(), a.attempt(), a.schemaVersion(),
                    "0".repeat(64), a.content().length, a.attributes(), Instant.EPOCH);
        }
    }

    public static class Accepted implements AcceptedFindingRepository {

        public final List<AcceptedFinding> stored = new ArrayList<>();

        @Override
        public void insertIfAbsent(AcceptedFinding accepted) {
            if (findByWorkItem(accepted.workItemId()).stream()
                    .noneMatch(a -> a.fingerprint().equals(accepted.fingerprint()))) {
                stored.add(accepted);
            }
        }

        @Override
        public List<AcceptedFinding> findByWorkItem(WorkItemId workItemId) {
            return stored.stream().filter(a -> a.workItemId().equals(workItemId)).toList();
        }
    }

    public static StageResults results(Optional<CodeChange> change) {
        return workItemId -> new StageResults.Results(change, List.of(), Optional.empty());
    }

    /** Knows one work item, of {@link #REQUESTER}. */
    public static WorkItemApi workItems(WorkItemId id) {
        var view = new WorkItemView(
                id, "demo", "default", "Do it", WorkItemStatus.IN_PROGRESS, "test", null, List.of(), 0,
                new WorkflowRef("simple", "1.2.0"), REQUESTER, false);
        return (WorkItemApi) Proxy.newProxyInstance(
                WorkItemApi.class.getClassLoader(), new Class<?>[] {WorkItemApi.class}, (proxy, method, args) -> {
                    if (method.getName().equals("find")) {
                        return id.equals(args[0]) ? Optional.of(view) : Optional.empty();
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }
}
