package dev.asf.operations.core.domain.model;

import java.util.List;
import java.util.UUID;

/**
 * What is known of an incident beside its alerts. {@code note} says why there is no analysis; {@code workItem},
 * {@code run} and {@code report} are null until there are any.
 */
public record Analysis(
        List<String> signals,
        List<RecentChange> deployments,
        String note,
        UUID workItem,
        UUID run,
        Report report) {

    public static final Analysis NONE = new Analysis(List.of(), List.of(), null, null, null, null);

    public Analysis {
        signals = List.copyOf(signals);
        deployments = List.copyOf(deployments);
    }

    Analysis withSignals(List<String> now) {
        return new Analysis(now, deployments, note, workItem, run, report);
    }

    Analysis withDeployments(List<RecentChange> now) {
        return new Analysis(signals, now, note, workItem, run, report);
    }

    Analysis withNote(String why) {
        return new Analysis(signals, deployments, why, workItem, run, report);
    }

    Analysis withWorkItem(UUID id) {
        return new Analysis(signals, deployments, null, id, run, report);
    }

    Analysis withReport(Report written, UUID by) {
        return new Analysis(signals, deployments, note, workItem, by, written);
    }
}
