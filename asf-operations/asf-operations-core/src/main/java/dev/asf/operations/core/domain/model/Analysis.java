package dev.asf.operations.core.domain.model;

import java.util.ArrayList;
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
        Report report,
        Proposal proposal,
        ActionExecution execution,
        List<UUID> hotfixes,
        String closedBy) {

    public static final Analysis NONE = new Analysis(List.of(), List.of(), null, null, null, null, null, null, List.of(), null);

    public Analysis {
        signals = List.copyOf(signals);
        deployments = List.copyOf(deployments);
        hotfixes = hotfixes == null ? List.of() : List.copyOf(hotfixes);
    }

    Analysis withSignals(List<String> now) {
        return new Analysis(now, deployments, note, workItem, run, report, proposal, execution, hotfixes, closedBy);
    }

    Analysis withDeployments(List<RecentChange> now) {
        return new Analysis(signals, now, note, workItem, run, report, proposal, execution, hotfixes, closedBy);
    }

    Analysis withNote(String why) {
        return new Analysis(signals, deployments, why, workItem, run, report, proposal, execution, hotfixes, closedBy);
    }

    Analysis withWorkItem(UUID id) {
        return new Analysis(signals, deployments, null, id, run, report, proposal, execution, hotfixes, closedBy);
    }

    Analysis withReport(Report written, UUID by) {
        return new Analysis(signals, deployments, note, workItem, by, written, proposal, execution, hotfixes, closedBy);
    }

    Analysis withHolder(UUID id) {
        return new Analysis(signals, deployments, note, id, run, report, proposal, execution, hotfixes, closedBy);
    }

    Analysis withProposal(Proposal made) {
        return new Analysis(signals, deployments, note, workItem, run, report, made, execution, hotfixes, closedBy);
    }

    Analysis withExecution(ActionExecution now) {
        return new Analysis(signals, deployments, note, workItem, run, report, proposal, now, hotfixes, closedBy);
    }

    Analysis withHotfix(UUID id) {
        var all = new ArrayList<>(hotfixes);
        all.add(id);
        return new Analysis(
                signals, deployments, note, workItem, run, report, proposal, execution, all, closedBy);
    }

    Analysis closed(String by) {
        return new Analysis(
                signals, deployments, note, workItem, run, report, proposal, execution, hotfixes, by);
    }
}
