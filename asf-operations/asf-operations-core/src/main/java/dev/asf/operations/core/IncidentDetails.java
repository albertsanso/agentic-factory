package dev.asf.operations.core;

import dev.asf.operations.core.domain.model.ActionExecution;
import dev.asf.operations.core.domain.model.Proposal;
import dev.asf.operations.core.domain.model.Alert;
import dev.asf.operations.core.domain.model.Incident;
import dev.asf.operations.core.domain.model.IncidentState;
import dev.asf.operations.core.domain.model.RecentChange;
import dev.asf.operations.core.domain.model.Report;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * An incident as people read it. {@code withoutReport} says why there is none, and is null while one is awaited.
 * {@code actions} are what this person may do with it: {@code CLOSE} and {@code HOTFIX}.
 */
public record IncidentDetails(
        UUID id,
        String repository,
        String state,
        Instant openedAt,
        int received,
        List<Alert> alerts,
        List<String> signals,
        List<RecentChange> deployments,
        UUID workItemId,
        String withoutReport,
        Report report,
        Proposal proposal,
        ActionExecution execution,
        List<UUID> hotfixes,
        String closedBy,
        List<String> actions) {

    public static IncidentDetails of(Incident incident, WorkItemApi workItems, boolean onCall) {
        var analysis = incident.analysis();
        var why = analysis.note();
        if (analysis.report() == null && analysis.workItem() != null) {
            why = workItems.find(new WorkItemId(analysis.workItem()))
                    .map(item -> item.status() == WorkItemStatus.BLOCKED
                            ? item.blockedReason()
                            : item.status() == WorkItemStatus.CANCELLED ? "The analysis was cancelled." : null)
                    .orElse(null);
        }
        var actions = new ArrayList<String>();
        if (onCall && analysis.report() != null) {
            actions.add("HOTFIX");
        }
        if (onCall && incident.state() != IncidentState.CLOSED) {
            actions.add("CLOSE");
        }
        return new IncidentDetails(
                incident.id(),
                incident.repository(),
                incident.state().name(),
                incident.openedAt(),
                incident.received(),
                incident.alerts(),
                analysis.signals(),
                analysis.deployments(),
                analysis.workItem(),
                why,
                analysis.report(),
                analysis.proposal(),
                analysis.execution(),
                analysis.hotfixes(),
                analysis.closedBy(),
                List.copyOf(actions));
    }
}
