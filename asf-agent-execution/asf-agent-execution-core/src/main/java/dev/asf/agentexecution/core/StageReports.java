package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.ChangeRef;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.model.StageReport;
import dev.asf.knowledge.api.ArtifactRecord;
import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.knowledge.api.StoredArtifact;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Optional;

/** What the finished runs of a work item produced, read from the artifact store and nowhere else. */
public class StageReports {

    /** The attributes that a report artifact is stored with. */
    public static final String AGENT_ROLE = "agentRole";

    public static final String DEFECTS_FOUND = "defectsFound";

    public static final String BASE_COMMIT = "baseCommit";
    public static final String THREE_WAY = "threeWay";

    private final ArtifactStore artifacts;

    public StageReports(ArtifactStore artifacts) {
        this.artifacts = artifacts;
    }

    /** The latest report of each stage, in the order in which these were written. */
    public List<StageReport> reports(WorkItemId workItemId) {
        return report(artifacts.latestPerStage(workItemId, ArtifactNames.REPORTS));
    }

    /** Every report of every round, oldest first: what a run is given of the work before it. */
    public List<StageReport> history(WorkItemId workItemId) {
        return report(artifacts.all(workItemId, ArtifactNames.REPORTS));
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
                .map(stored -> ArtifactContents.changeSet(stored.content()));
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
