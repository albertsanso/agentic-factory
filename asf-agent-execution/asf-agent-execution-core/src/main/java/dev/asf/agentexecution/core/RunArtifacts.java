package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.ProducedType;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.model.TaskMerge;
import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.knowledge.api.NewArtifact;
import dev.asf.platform.kernel.WorkItemId;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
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
        storeReport(run, attempt, produces, report, defectsFound, Map.of());
    }

    /** A plan, with the commit that it was made on. */
    public void storePlan(Run run, int attempt, ProducedType produces, String plan, String baseCommit) {
        storeReport(run, attempt, produces, plan, false, Map.of(StageReports.BASE_COMMIT, baseCommit));
    }

    private void storeReport(
            Run run, int attempt, ProducedType produces, String report, boolean defectsFound, Map<String, String> more) {
        var attributes = new HashMap<>(more);
        attributes.put(StageReports.AGENT_ROLE, run.task().agentRole());
        attributes.put(StageReports.DEFECTS_FOUND, Boolean.toString(defectsFound));
        artifacts.store(new NewArtifact(
                id(run, attempt, produces.type()),
                run.task().workItemId(),
                run.task().artifactStage(),
                produces.type(),
                produces.version(),
                run.id(),
                attempt,
                attributes,
                report.getBytes(StandardCharsets.UTF_8)));
    }

    /** The change of a run of a task gets a type of its own, so that nobody takes it for that of the work item. */
    public void storeChanges(Run run, int attempt, RunChanges changes) {
        var ofTask = run.task().planTask() != null;
        artifacts.store(new NewArtifact(
                changesId(run, attempt),
                run.task().workItemId(),
                run.task().artifactStage(),
                ofTask ? ArtifactNames.TASK_CHANGE_SET : ArtifactNames.CHANGE_SET,
                ofTask ? ArtifactNames.TASK_CHANGE_SET_VERSION : ArtifactNames.CHANGE_SET_VERSION,
                run.id(),
                attempt,
                attributes(changes),
                changes.patch().bytes()));
    }

    /** The change that the ended run of a task made. */
    public Optional<RunChanges> changesOfTask(Run run) {
        return artifacts.find(changesId(run, run.attempt())).map(ArtifactContents::changeSet);
    }

    private static UUID changesId(Run run, int attempt) {
        return id(run, attempt,
                run.task().planTask() == null ? ArtifactNames.CHANGE_SET : ArtifactNames.TASK_CHANGE_SET);
    }

    /**
     * What the change of the work item is with that of a task. It is a change set of the stage, as if one run had made it.
     * It names the run of the task, and no attempt: a merge wrote it.
     */
    public void storeMergedChanges(TaskMerge merge, RunChanges changes) {
        artifacts.store(new NewArtifact(
                UUID.nameUUIDFromBytes((merge.id() + "/" + ArtifactNames.CHANGE_SET).getBytes(StandardCharsets.UTF_8)),
                merge.workItemId(),
                merge.stage(),
                ArtifactNames.CHANGE_SET,
                ArtifactNames.CHANGE_SET_VERSION,
                merge.runId(),
                StageReports.MERGE_ATTEMPT,
                attributes(changes),
                changes.patch().bytes()));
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
                changes.patch().bytes()));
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
