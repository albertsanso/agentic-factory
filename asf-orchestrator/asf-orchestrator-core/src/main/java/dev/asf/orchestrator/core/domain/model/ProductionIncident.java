package dev.asf.orchestrator.core.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** The incident of an analysis, as the agent is told of it. All texts were written by machines and people. */
public record ProductionIncident(List<Alert> alerts, List<String> signals, List<Deployment> deployments) {

    public ProductionIncident {
        alerts = List.copyOf(alerts);
        signals = List.copyOf(signals);
        deployments = List.copyOf(deployments);
    }

    public record Alert(
            Map<String, String> labels, Map<String, String> annotations, Instant startsAt, boolean resolved) {}

    public record Deployment(String commit, Instant deployedAt, List<String> workItems, List<Commit> commits) {}

    public record Commit(String sha, String subject) {}
}
