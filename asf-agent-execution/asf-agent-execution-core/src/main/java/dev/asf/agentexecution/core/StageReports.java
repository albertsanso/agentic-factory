package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.RunStart;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.platform.kernel.Patch;
import dev.asf.agentexecution.core.domain.model.ChangeRef;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.model.StageReport;
import dev.asf.knowledge.api.ArtifactRecord;
import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.knowledge.api.StoredArtifact;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** What the finished runs of a work item produced, read from the artifact store and nowhere else. */
public class StageReports {

    /** The attributes that a report artifact is stored with. */
    public static final String AGENT_ROLE = "agentRole";

    public static final String DEFECTS_FOUND = "defectsFound";

    public static final String BASE_COMMIT = "baseCommit";
    public static final String THREE_WAY = "threeWay";

    /** The attempt of a change set that a merge wrote; those of runs count from 1. */
    static final int MERGE_ATTEMPT = 0;

    private static final String EMPTY_SHA256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    private final ArtifactStore artifacts;

    public StageReports(ArtifactStore artifacts) {
        this.artifacts = artifacts;
    }

    /** The latest report of each stage, in the order in which these were written. */
    public List<StageReport> reports(WorkItemId workItemId) {
        return report(artifacts.latestPerStage(workItemId, ArtifactNames.REPORTS));
    }

    /** The latest report of each stage, taken apart, in the order in which these were written. */
    public List<ReportDetails> agentReports(WorkItemId workItemId) {
        return artifacts.latestPerStage(workItemId, ArtifactNames.REPORTS).stream()
                .map(artifact -> ArtifactContents.agentReport(
                        artifact.record().stage(),
                        artifact.record().attributes().getOrDefault(AGENT_ROLE, ""),
                        artifact.content()))
                .toList();
    }

    /**
     * Every report and check report of every round, oldest first: what a run is given of the work before it. A check
     * report is that of {@code factory-checks}; it is not the latest report of its stage.
     */
    public List<StageReport> history(WorkItemId workItemId) {
        return report(artifacts.all(workItemId, ArtifactNames.HISTORY));
    }

    /**
     * As {@link #history(WorkItemId)}, for a run of {@code task}: without the reports of other tasks, which may speak of
     * code that is not in its sandbox.
     */
    public List<StageReport> history(RunTask task) {
        return task.planTask() == null
                ? history(task.workItemId())
                : report(artifacts.all(task.workItemId(), ArtifactNames.HISTORY).stream()
                        .filter(artifact -> !artifact.record().stage().contains("/")
                                || artifact.record().stage().equals(task.artifactStage()))
                        .toList());
    }

    /**
     * As {@link #history(RunTask)} was for {@code task} at {@code before}: what a replay of its run is given. Reports
     * that were written since are left out.
     */
    public List<StageReport> history(RunTask task, Instant before) {
        return report(artifacts.all(task.workItemId(), ArtifactNames.HISTORY).stream()
                .filter(artifact -> artifact.record().createdAt().isBefore(before))
                .filter(artifact -> task.planTask() == null
                        || !artifact.record().stage().contains("/")
                        || artifact.record().stage().equals(task.artifactStage()))
                .toList());
    }

    /** Every change set of the work item, oldest first, without content. */
    public List<ArtifactRecord> changeSets(WorkItemId workItemId) {
        return artifacts.records(workItemId, List.of(ArtifactNames.CHANGE_SET));
    }

    /** What was written as the notes of a release under this ID. */
    public Optional<ReleaseNotesDetails> releaseNotes(WorkItemId draftId) {
        return artifacts.latest(draftId, ArtifactNames.RELEASE_NOTES)
                .map(artifact -> ArtifactContents.releaseNotes(artifact.content()));
    }

    /** What was proposed for the scope of an iteration under this ID. */
    public Optional<ScopeProposalDetails> scopeProposal(WorkItemId proposalId) {
        return artifacts.latest(proposalId, ArtifactNames.SCOPE_PROPOSAL)
                .map(artifact -> ArtifactContents.scopeProposal(artifact.content()));
    }

    /** The latest plan of the work item. */
    public Optional<PlanDetails> plan(WorkItemId workItemId) {
        return artifacts.latest(workItemId, ArtifactNames.PLAN)
                .map(artifact -> new PlanDetails(
                        artifact.record().runId(),
                        artifact.record().attributes().get(BASE_COMMIT),
                        ArtifactContents.plan(artifact.content())));
    }

    /**
     * The state that a run of a task starts from if it starts now: the newest change set, or the commit that was planned
     * on. The content of a change set is not read.
     */
    public RunStart startOfTask(WorkItemId workItemId) {
        return newest(workItemId).orElseGet(() -> artifacts
                .latestRecord(workItemId, ArtifactNames.PLAN)
                .map(plan -> new RunStart(plan.attributes().get(BASE_COMMIT), null, null, null))
                .orElseThrow(() -> new IllegalStateException("Work item " + workItemId.value() + " has no plan")));
    }

    /** The newest change set as a starting point. */
    public Optional<RunStart> newest(WorkItemId workItemId) {
        return artifacts.latestRecord(workItemId, ArtifactNames.CHANGE_SET)
                .map(record -> new RunStart(
                        record.attributes().get(BASE_COMMIT), record.id(), record.sha256(), null));
    }

    /** The changes that {@code start} names; none but the commit if it names no change set. */
    public RunChanges changes(RunStart start) {
        if (start.changeSet() == null) {
            return new RunChanges(start.baseCommit(), Patch.of(new byte[0]));
        }
        return artifacts.find(start.changeSet())
                .map(ArtifactContents::changeSet)
                .orElseThrow(() -> new IllegalStateException("There is no change set " + start.changeSet()));
    }

    /** Names what a run starts from, without its content: its pinned start, or the newest change set. */
    public Optional<ChangeRef> startRef(RunTask task) {
        var start = task.start();
        return start == null
                ? changeRef(task.workItemId())
                : Optional.of(new ChangeRef(
                        start.baseCommit(),
                        start.sha256() == null ? EMPTY_SHA256 : start.sha256(),
                        start.threeWay(),
                        start.merge() != null));
    }

    private static List<StageReport> report(List<StoredArtifact> artifacts) {
        return artifacts.stream()
                .map(artifact -> new StageReport(
                        artifact.record().stage(),
                        artifact.record().attributes().getOrDefault(AGENT_ROLE, ""),
                        ArtifactContents.reportText(artifact.content()),
                        Boolean.parseBoolean(artifact.record().attributes().get(DEFECTS_FOUND))))
                .toList();
    }

    /** The newest change set of the work item: that of the latest stage that had one, or an imported one. */
    public Optional<RunChanges> changes(WorkItemId workItemId) {
        return artifacts.latest(workItemId, ArtifactNames.CHANGE_SET)
                .map(ArtifactContents::changeSet);
    }

    /** The change set that delivery imported last. */
    public Optional<RunChanges> importedChanges(WorkItemId workItemId) {
        return artifacts.all(workItemId, List.of(ArtifactNames.CHANGE_SET)).stream()
                .filter(artifact -> artifact.record().stage().equals(ArtifactNames.DELIVERY_STAGE))
                .reduce((_, later) -> later)
                .map(ArtifactContents::changeSet);
    }

    /**
     * The change set of the latest run of {@code stage} other than {@code current}. If {@code current} is no run but the
     * tasks of the stage, whose merges wrote the latest one, there was no round before it.
     */
    public Optional<RunChanges> previousChanges(WorkItemId workItemId, String stage, RunId current) {
        var ofStage = artifacts.all(workItemId, List.of(ArtifactNames.CHANGE_SET)).stream()
                .filter(artifact -> artifact.record().stage().equals(stage))
                .toList();
        if (!ofStage.isEmpty()
                && ofStage.getLast().record().attempt() == MERGE_ATTEMPT
                && ofStage.getLast().record().runId() != null) {
            return Optional.empty();
        }
        return ofStage.stream()
                .filter(artifact -> !current.equals(artifact.record().runId()))
                .reduce((_, later) -> later)
                .map(ArtifactContents::changeSet);
    }

    /** Names the newest change set, without its content. */
    public Optional<ChangeRef> changeRef(WorkItemId workItemId) {
        return artifacts.latestRecord(workItemId, ArtifactNames.CHANGE_SET).map(StageReports::ref);
    }

    private static ChangeRef ref(ArtifactRecord record) {
        return new ChangeRef(
                record.attributes().get(BASE_COMMIT),
                record.sha256(),
                Boolean.parseBoolean(record.attributes().get(THREE_WAY)));
    }
}
