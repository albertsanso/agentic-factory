package dev.asf.agentexecution.core;

import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Optional;

/** Reads the incident reports that runs stored. */
public class IncidentReports {

    private final ArtifactStore artifacts;

    public IncidentReports(ArtifactStore artifacts) {
        this.artifacts = artifacts;
    }

    public Optional<IncidentReportDetails> latest(WorkItemId workItemId) {
        var stored = artifacts.all(workItemId, List.of(ArtifactNames.INCIDENT_REPORT));
        if (stored.isEmpty()) {
            return Optional.empty();
        }
        var last = stored.getLast();
        return Optional.of(ArtifactContents.incidentReport(last.record().runId(), last.content()));
    }
}
