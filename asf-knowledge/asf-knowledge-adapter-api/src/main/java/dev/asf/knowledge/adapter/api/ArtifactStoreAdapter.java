package dev.asf.knowledge.adapter.api;

import dev.asf.knowledge.api.ArtifactRecord;
import dev.asf.knowledge.api.ArtifactRejectedException;
import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.knowledge.api.NewArtifact;
import dev.asf.knowledge.api.StoredArtifact;
import dev.asf.knowledge.core.ArtifactDetails;
import dev.asf.knowledge.core.InvalidArtifactException;
import dev.asf.knowledge.core.application.findartifact.FindArtifactQuery;
import dev.asf.knowledge.core.application.findartifactversions.FindArtifactVersionsQuery;
import dev.asf.knowledge.core.application.findlatestartifact.FindLatestArtifactQuery;
import dev.asf.knowledge.core.application.findrunartifacts.FindRunArtifactsQuery;
import dev.asf.knowledge.core.application.findworkitemrecords.FindWorkItemRecordsQuery;
import dev.asf.knowledge.core.application.findstageartifacts.FindStageArtifactsQuery;
import dev.asf.knowledge.core.application.findworkitemartifacts.FindWorkItemArtifactsQuery;
import dev.asf.knowledge.core.application.storeartifact.StoreArtifactCommand;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link ArtifactStore} to other contexts in the same process. */
public class ArtifactStoreAdapter implements ArtifactStore {

    private final CommandBus commands;
    private final QueryBus queries;

    public ArtifactStoreAdapter(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @Override
    public ArtifactRecord store(NewArtifact artifact) {
        try {
            var response = commands.push(new StoreArtifactCommand(
                    artifact.id(),
                    artifact.workItemId(),
                    artifact.stage(),
                    artifact.type(),
                    artifact.schemaVersion(),
                    artifact.runId(),
                    artifact.attempt(),
                    artifact.attributes(),
                    artifact.content()));
            if (!response.isSuccess()) {
                throw new IllegalStateException("The artifact " + artifact.id() + " cannot be stored");
            }
            return record((ArtifactDetails) response.getResponse());
        } catch (InvalidArtifactException e) {
            throw new ArtifactRejectedException(e.getMessage());
        }
    }

    @Override
    public Optional<StoredArtifact> find(UUID id) {
        DomainQueryResponse<dev.asf.knowledge.core.StoredArtifact> response = queries.push(new FindArtifactQuery(id));
        return response.isSuccess() ? Optional.of(stored(response.getResponse())) : Optional.empty();
    }

    @Override
    public Optional<StoredArtifact> latest(WorkItemId workItemId, String type) {
        DomainQueryResponse<dev.asf.knowledge.core.StoredArtifact> response =
                queries.push(new FindLatestArtifactQuery(workItemId, type, true));
        return response.isSuccess() ? Optional.of(stored(response.getResponse())) : Optional.empty();
    }

    @Override
    public Optional<ArtifactRecord> latestRecord(WorkItemId workItemId, String type) {
        DomainQueryResponse<dev.asf.knowledge.core.StoredArtifact> response =
                queries.push(new FindLatestArtifactQuery(workItemId, type, false));
        return response.isSuccess()
                ? Optional.of(record(response.getResponse().artifact()))
                : Optional.empty();
    }

    @Override
    public List<StoredArtifact> latestPerStage(WorkItemId workItemId, List<String> types) {
        DomainQueryResponse<List<dev.asf.knowledge.core.StoredArtifact>> response =
                queries.push(new FindStageArtifactsQuery(workItemId, types));
        return response.getResponse().stream().map(ArtifactStoreAdapter::stored).toList();
    }

    @Override
    public List<StoredArtifact> all(WorkItemId workItemId, List<String> types) {
        DomainQueryResponse<List<dev.asf.knowledge.core.StoredArtifact>> response =
                queries.push(new FindWorkItemArtifactsQuery(workItemId, types));
        return response.getResponse().stream().map(ArtifactStoreAdapter::stored).toList();
    }

    @Override
    public List<ArtifactRecord> records(WorkItemId workItemId, List<String> types) {
        DomainQueryResponse<List<ArtifactDetails>> response =
                queries.push(new FindWorkItemRecordsQuery(workItemId, types));
        return response.getResponse().stream().map(ArtifactStoreAdapter::record).toList();
    }

    @Override
    public List<ArtifactRecord> ofRun(RunId runId) {
        DomainQueryResponse<List<ArtifactDetails>> response = queries.push(new FindRunArtifactsQuery(runId));
        return response.getResponse().stream().map(ArtifactStoreAdapter::record).toList();
    }

    @Override
    public List<ArtifactRecord> versions(WorkItemId workItemId, String stage, String type) {
        DomainQueryResponse<List<ArtifactDetails>> response =
                queries.push(new FindArtifactVersionsQuery(workItemId, stage, type));
        return response.getResponse().stream().map(ArtifactStoreAdapter::record).toList();
    }

    private static StoredArtifact stored(dev.asf.knowledge.core.StoredArtifact stored) {
        return new StoredArtifact(record(stored.artifact()), stored.content());
    }

    private static ArtifactRecord record(ArtifactDetails artifact) {
        return new ArtifactRecord(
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
