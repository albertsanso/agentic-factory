package dev.asf.operations.core.application.proposerollback;

import dev.asf.operations.core.ActionProposals;
import dev.asf.operations.core.domain.model.Incident;
import dev.asf.operations.core.domain.model.IncidentState;
import dev.asf.operations.core.domain.port.IncidentRepository;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ProposeRollbackCommandHandler extends DomainCommandHandler<ProposeRollbackCommand> {

    private final IncidentRepository incidents;
    private final ActionProposals proposals;
    private final WorkItemApi workItems;

    public ProposeRollbackCommandHandler(
            IncidentRepository incidents, ActionProposals proposals, WorkItemApi workItems) {
        this.incidents = incidents;
        this.proposals = proposals;
        this.workItems = workItems;
    }

    @Override
    public DomainCommandResponse handle(ProposeRollbackCommand command) {
        var found = incidents.findByWorkItem(command.workItemId()).orElse(null);
        if (found != null && !found.analysis().signals().isEmpty()) {
            incidents.exclusively(found.repository(), () -> {
                propose(incidents.findByWorkItem(command.workItemId()).orElseThrow(), command.workItemId());
                return null;
            });
        }
        return DomainCommandResponse.successResponse(command.workItemId());
    }

    private void propose(Incident incident, UUID id) {
        var workItem = new WorkItemId(id);
        var blocked = workItems.find(workItem)
                .map(item -> item.status() == WorkItemStatus.BLOCKED)
                .orElse(false);
        if (!blocked || incident.state() == IncidentState.ACTING || incident.state() == IncidentState.CLOSED
                || !proposals.hasRollback(incident)) {
            return;
        }
        // The work item names the run that it waits for; without one it takes this.
        var own = UUID.nameUUIDFromBytes(("no-analysis:" + id).getBytes(StandardCharsets.UTF_8));
        var run = workItems.awaitAction(workItem, new RunId(own)).orElse(null);
        if (run != null && proposals.propose(incident, null, run.value())) {
            if (!incidents.update(incident)) {
                throw new IllegalStateException("The incident changed while a rollback was proposed");
            }
            proposals.openGate(incident);
        }
    }
}
