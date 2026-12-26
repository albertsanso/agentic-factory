package dev.asf.knowledge.core.domain.port;

import dev.asf.knowledge.core.domain.model.Artifact;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ArtifactRepository {

    Optional<Artifact> find(UUID id);

    /** The highest version of the work item, stage and type, or 0. */
    int latestVersion(WorkItemId workItemId, String stage, String type);

    /**
     * Stores the artifact and its content, and publishes the events it recorded, in one transaction. Returns false,
     * and stores nothing, if its id or its version of the work item, stage and type is taken.
     */
    boolean add(Artifact artifact, byte[] content);

    /** The newest artifact of a type across the stages of a work item. */
    Optional<Artifact> latest(WorkItemId workItemId, String type);

    /** The newest artifact of any of the types in each stage, in the order in which these were written. */
    List<Artifact> latestPerStage(WorkItemId workItemId, List<String> types);

    /** Every artifact of any of the types of a work item, oldest first. */
    List<Artifact> all(WorkItemId workItemId, List<String> types);

    /** Every artifact that names a run, oldest first. */
    List<Artifact> ofRun(RunId runId);

    /** Every version of one stage, oldest first. */
    List<Artifact> versions(WorkItemId workItemId, String stage, String type);
}
