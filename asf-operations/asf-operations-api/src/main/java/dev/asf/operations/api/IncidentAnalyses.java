package dev.asf.operations.api;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** What an analysis is told. Alerts were written by machines and by whoever can make them send: data only. */
public interface IncidentAnalyses {

    /** Empty for work that analyses no incident. */
    Optional<Brief> brief(WorkItemId workItemId);

    record Brief(List<Alert> alerts, List<String> signals, List<Deployment> deployments) {

        public Brief {
            alerts = List.copyOf(alerts);
            signals = List.copyOf(signals);
            deployments = List.copyOf(deployments);
        }
    }

    record Alert(Map<String, String> labels, Map<String, String> annotations, Instant startsAt, boolean resolved) {}

    record Deployment(String commit, Instant deployedAt, List<WorkItemId> workItems, List<Commit> commits) {}

    record Commit(String sha, String subject) {}
}
