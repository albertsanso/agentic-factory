package dev.asf.operations.core.application.prepareincident;

import java.util.List;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.RecentDeployment;
import dev.asf.operations.core.domain.model.Incident;
import dev.asf.operations.core.domain.model.IncidentState;
import dev.asf.operations.core.domain.model.RecentChange;
import dev.asf.operations.core.domain.port.IncidentRepository;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.IncidentWork;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class PrepareIncidentCommandHandler extends DomainCommandHandler<PrepareIncidentCommand> {

    private static final Duration BEFORE = Duration.ofHours(24);

    private final IncidentRepository incidents;
    private final ChangeDeliveryApi delivery;
    private final IncidentWork work;
    private final WorkItemApi workItems;
    private final RunApi runs;
    private final int maxOpen;

    public PrepareIncidentCommandHandler(
            IncidentRepository incidents,
            ChangeDeliveryApi delivery,
            IncidentWork work,
            WorkItemApi workItems,
            RunApi runs,
            int maxOpen) {
        this.incidents = incidents;
        this.delivery = delivery;
        this.work = work;
        this.workItems = workItems;
        this.runs = runs;
        this.maxOpen = maxOpen;
    }

    @Override
    public DomainCommandResponse handle(PrepareIncidentCommand command) {
        var found = incidents.find(command.incidentId()).filter(PrepareIncidentCommandHandler::awaits).orElse(null);
        if (found == null) {
            return DomainCommandResponse.successResponse(command.incidentId());
        }
        // The platform is asked before the lock is taken.
        var deployments = delivery
                .productionDeployments(found.repository(), found.openedAt().minus(BEFORE), found.openedAt())
                .stream()
                .map(PrepareIncidentCommandHandler::change)
                .toList();
        incidents.exclusively(found.repository(), () -> {
            incidents.find(command.incidentId()).filter(PrepareIncidentCommandHandler::awaits).ifPresent(incident -> {
                incident.deployed(deployments);
                analyse(incident);
                if (!incidents.update(incident)) {
                    // An alert joined meanwhile: nothing of this is kept, and the event is delivered again.
                    throw new IllegalStateException("The incident changed while it was prepared");
                }
            });
            return null;
        });
        return DomainCommandResponse.successResponse(command.incidentId());
    }

    private static boolean awaits(Incident incident) {
        return incident.state() == IncidentState.OPEN && incident.analysis().note() == null;
    }

    private void analyse(Incident incident) {
        var running = incidents.analysing(incident.repository()).stream()
                .filter(other -> runs(other.analysis().workItem()))
                .count();
        if (running >= maxOpen) {
            var why = "The repository already has " + running + " analyses, as many as are allowed.";
            incident.withoutAnalysis(why);
            holdForRollback(incident, why);
            return;
        }
        if (incident.analysis().deployments().isEmpty()) {
            incident.withoutAnalysis("No deployment to production is known, so there is no code to start from.");
            return;
        }
        var commit = incident.analysis().deployments().getFirst().commit();
        var id = new WorkItemId(named("incident:" + incident.id()));
        var refused = work.open(
                id, incident.repository(), commit,
                "Analyse the incident in production of %s, with commit %s deployed"
                        .formatted(incident.repository(), commit));
        if (refused.isPresent()) {
            incident.withoutAnalysis(refused.get());
            return;
        }
        // The code as it is deployed, with its history.
        runs.importChange(
                id, named("incident-change:" + incident.id()), new CodeChange(commit, Patch.of(new byte[0]), false));
        incident.analysing(id.value());
    }

    /** After a regression, a blocked work item at which a rollback can be proposed also without an analysis. */
    private void holdForRollback(Incident incident, String why) {
        if (incident.analysis().signals().isEmpty() || incident.analysis().deployments().isEmpty()) {
            return;
        }
        var id = new WorkItemId(named("incident:" + incident.id()));
        var commit = incident.analysis().deployments().getFirst().commit();
        if (work.open(id, incident.repository(), commit,
                "Decide about the regression of %s, with commit %s deployed"
                        .formatted(incident.repository(), commit)).isEmpty()) {
            incident.heldBy(id.value());
            workItems.block(id, null, why, List.of());
        }
    }

    /** Work that ended or is blocked costs nothing more, so it does not count against the limit. */
    private boolean runs(UUID workItem) {
        return workItems.find(new WorkItemId(workItem))
                .map(item -> item.status() != WorkItemStatus.BLOCKED
                        && item.status() != WorkItemStatus.CANCELLED
                        && item.status() != WorkItemStatus.DONE)
                .orElse(false);
    }

    private static UUID named(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
    }

    private static RecentChange change(RecentDeployment deployment) {
        return new RecentChange(
                deployment.commit(),
                deployment.previousCommit(),
                deployment.deployedAt(),
                deployment.workItems().stream().map(WorkItemId::value).toList(),
                deployment.commits().stream()
                        .map(commit -> new RecentChange.Commit(commit.sha(), commit.subject()))
                        .toList());
    }
}
