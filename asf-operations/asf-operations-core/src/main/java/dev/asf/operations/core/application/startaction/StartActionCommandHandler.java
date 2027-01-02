package dev.asf.operations.core.application.startaction;

import dev.asf.operations.core.WorkflowOutcomeUnknown;
import dev.asf.operations.core.WorkflowRefused;
import dev.asf.operations.core.domain.model.ActionExecution.State;
import dev.asf.operations.core.domain.model.Incident;
import dev.asf.operations.core.domain.model.IncidentState;
import dev.asf.operations.core.domain.port.IncidentRepository;
import dev.asf.operations.core.domain.port.ProductionWorkflows;
import java.time.Clock;
import java.util.function.Consumer;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Three steps: what is needed to ask the platform, then that it starts, stored, and only then the request. A process
 * that stops after the second leaves an outcome that is unknown, and the request is not repeated. The command comes
 * with the delivery of an event, in whose transaction the stored start would be lost with the process: hence
 * {@code durably}.
 */
public class StartActionCommandHandler extends DomainCommandHandler<StartActionCommand> {

    private final IncidentRepository incidents;
    private final ProductionWorkflows workflows;
    private final Clock clock;

    public StartActionCommandHandler(IncidentRepository incidents, ProductionWorkflows workflows, Clock clock) {
        this.incidents = incidents;
        this.workflows = workflows;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(StartActionCommand command) {
        var id = command.incidentId();
        var found = incidents.find(id).filter(one -> one.state() == IncidentState.ACTING).orElse(null);
        if (found == null) {
            return DomainCommandResponse.successResponse(id);
        }
        var execution = found.analysis().execution();
        if (execution != null) {
            if (execution.state() == State.STARTING) {
                change(found, incident -> incident.actionOutcomeUnknown(
                        "The factory stopped while it started the action."));
            }
            return DomainCommandResponse.successResponse(id);
        }
        var proposal = found.analysis().proposal();
        ProductionWorkflows.Start start;
        try {
            start = workflows.prepare(found.repository());
        } catch (WorkflowRefused refused) {
            change(found, incident -> {
                incident.actionStarting(clock.instant());
                incident.actionFailed(refused.getMessage());
            });
            return DomainCommandResponse.successResponse(id);
        }
        change(found, incident -> incident.actionStarting(clock.instant()));
        try {
            start.send(proposal.workflow(), proposal.ref(), proposal.inputs());
            change(found, Incident::actionStarted);
        } catch (WorkflowRefused refused) {
            change(found, incident -> incident.actionFailed(refused.getMessage()));
        } catch (WorkflowOutcomeUnknown unknown) {
            change(found, incident -> incident.actionOutcomeUnknown(unknown.getMessage()));
        }
        return DomainCommandResponse.successResponse(id);
    }

    /** On the incident as it is now, under the lock of its repository. */
    private void change(Incident known, Consumer<Incident> change) {
        incidents.durably(known.repository(), () -> {
            var incident = incidents.find(known.id()).orElseThrow();
            change.accept(incident);
            if (!incidents.update(incident)) {
                throw new IllegalStateException("The incident changed while its action was started");
            }
            return null;
        });
    }
}
