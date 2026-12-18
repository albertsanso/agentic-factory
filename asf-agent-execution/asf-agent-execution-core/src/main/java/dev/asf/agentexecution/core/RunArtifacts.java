package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.ProducedType;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.knowledge.api.NewArtifact;
import dev.asf.platform.kernel.WorkItemId;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

/**
 * Stores what a run produced. The id of each artifact follows from the run, its attempt and the type, so that a
 * worker that reports again stores nothing twice.
 */
public class RunArtifacts {

    private final ArtifactStore artifacts;

    public RunArtifacts(ArtifactStore artifacts) {
        this.artifacts = artifacts;
    }

    /**
     * @param report the report as JSON, which must follow the schema of {@code produces}
     * @throws dev.asf.knowledge.api.ArtifactRejectedException if it does not
     */
    public void storeReport(Run run, int attempt, ProducedType produces, String report, boolean defectsFound) {
        artifacts.store(new NewArtifact(
                id(run, attempt, produces.type()),
                run.task().workItemId(),
                run.task().stage(),
                produces.type(),
                produces.version(),
                run.id(),
                attempt,
                Map.of(
                        StageReports.AGENT_ROLE, run.task().agentRole(),
                        StageReports.DEFECTS_FOUND, Boolean.toString(defectsFound)),
                report.getBytes(StandardCharsets.UTF_8)));
    }

    public void storeChanges(Run run, int attempt, RunChanges changes) {
        artifacts.store(new NewArtifact(
                id(run, attempt, ArtifactNames.CHANGE_SET),
                run.task().workItemId(),
                run.task().stage(),
                ArtifactNames.CHANGE_SET,
                ArtifactNames.CHANGE_SET_VERSION,
                run.id(),
                attempt,
                attributes(changes),
                ArtifactContents.changeSet(changes)));
    }

    /** A change that delivery imported from the branch of a pull request. */
    public void storeImportedChanges(WorkItemId workItemId, UUID importId, RunChanges changes) {
        artifacts.store(new NewArtifact(
                importId,
                workItemId,
                ArtifactNames.DELIVERY_STAGE,
                ArtifactNames.CHANGE_SET,
                ArtifactNames.CHANGE_SET_VERSION,
                null,
                0,
                attributes(changes),
                ArtifactContents.changeSet(changes)));
    }

    private static Map<String, String> attributes(RunChanges changes) {
        return Map.of(
                StageReports.BASE_COMMIT, changes.baseCommit(),
                StageReports.THREE_WAY, Boolean.toString(changes.threeWay()));
    }

    private static UUID id(Run run, int attempt, String type) {
        return UUID.nameUUIDFromBytes((run.id() + "/" + attempt + "/" + type).getBytes(StandardCharsets.UTF_8));
    }
}
