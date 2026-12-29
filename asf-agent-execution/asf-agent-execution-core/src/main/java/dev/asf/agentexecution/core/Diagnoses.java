package dev.asf.agentexecution.core;

import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Optional;

/** Reads the diagnoses that runs stored. */
public class Diagnoses {

    private final ArtifactStore artifacts;

    public Diagnoses(ArtifactStore artifacts) {
        this.artifacts = artifacts;
    }

    public Optional<DiagnosisDetails> latest(WorkItemId workItemId) {
        var stored = artifacts.all(workItemId, List.of(ArtifactNames.DIAGNOSIS));
        if (stored.isEmpty()) {
            return Optional.empty();
        }
        var last = stored.getLast();
        return Optional.of(ArtifactContents.diagnosis(last.record().runId(), last.content()));
    }
}
