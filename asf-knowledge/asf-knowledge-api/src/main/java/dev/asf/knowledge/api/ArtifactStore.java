package dev.asf.knowledge.api;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Stores the outputs of runs, immutable and versioned per work item, stage and type. */
public interface ArtifactStore {

    /**
     * Validates the content against its type, then stores it as the next version of its work item, stage and type.
     *
     * @throws ArtifactRejectedException if the type is unknown or the content breaks its schema
     */
    ArtifactRecord store(NewArtifact artifact);

    Optional<StoredArtifact> find(UUID id);

    /** The newest artifact of a type across the stages of a work item. */
    Optional<StoredArtifact> latest(WorkItemId workItemId, String type);

    /** Like {@link #latest}, without its content. */
    Optional<ArtifactRecord> latestRecord(WorkItemId workItemId, String type);

    /**
     * The newest artifact of any of the types in each stage, in the order in which these were written. More than one
     * type is for a stage whose earlier rounds were stored as an older type.
     */
    List<StoredArtifact> latestPerStage(WorkItemId workItemId, List<String> types);

    /** Every artifact of any of the types of a work item, oldest first: all rounds of all stages. */
    List<StoredArtifact> all(WorkItemId workItemId, List<String> types);

    /** Like {@link #all}, without their content. */
    List<ArtifactRecord> records(WorkItemId workItemId, List<String> types);

    /** Every artifact that names a run, oldest first, without content. */
    List<ArtifactRecord> ofRun(RunId runId);

    /** Every version of one stage, oldest first. */
    List<ArtifactRecord> versions(WorkItemId workItemId, String stage, String type);
}
