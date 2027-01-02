package dev.asf.operations.core.application.closeincident;

import dev.asf.operations.core.OnCall;
import dev.asf.operations.core.domain.model.IncidentState;
import dev.asf.operations.core.domain.port.IncidentRepository;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemApi;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** An analysis that still runs or waits ends with the incident, and its gate is withdrawn with it. */
public class CloseIncidentCommandHandler extends DomainCommandHandler<CloseIncidentCommand> {

    private final IncidentRepository incidents;
    private final OnCall onCall;
    private final WorkItemApi workItems;

    public CloseIncidentCommandHandler(IncidentRepository incidents, OnCall onCall, WorkItemApi workItems) {
        this.incidents = incidents;
        this.onCall = onCall;
        this.workItems = workItems;
    }

    @Override
    public DomainCommandResponse handle(CloseIncidentCommand command) {
        var checked = onCall.check(command.incidentId(), command.person());
        if (checked.rejection() != null) {
            return DomainCommandResponse.failResponse(checked.rejection());
        }
        incidents.exclusively(checked.incident().repository(), () -> {
            var incident = incidents.find(command.incidentId()).orElseThrow();
            if (incident.state() != IncidentState.CLOSED) {
                incident.close(command.person());
                if (!incidents.update(incident)) {
                    throw new IllegalStateException("The incident changed while it was closed");
                }
                if (incident.analysis().workItem() != null) {
                    workItems.closed(new WorkItemId(incident.analysis().workItem()), "the incident was closed");
                }
            }
            return null;
        });
        return DomainCommandResponse.successResponse(command.incidentId());
    }
}
