package dev.asf.operations.core.application.publishincidentreport;

import dev.asf.operations.core.ActionProposals;
import dev.asf.operations.core.domain.model.Incident;
import dev.asf.governance.api.GateApi;
import dev.asf.platform.kernel.RunId;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.agentexecution.api.IncidentReport;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.operations.core.domain.model.IncidentState;
import dev.asf.operations.core.domain.model.Report;
import dev.asf.operations.core.domain.port.IncidentRepository;
import dev.asf.platform.kernel.WorkItemId;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class PublishIncidentReportCommandHandler extends DomainCommandHandler<PublishIncidentReportCommand> {

    private final IncidentRepository incidents;
    private final StageResults results;
    private final ActionProposals proposals;
    private final GateApi gates;
    private final WorkItemApi workItems;

    public PublishIncidentReportCommandHandler(
            IncidentRepository incidents,
            StageResults results,
            ActionProposals proposals,
            GateApi gates,
            WorkItemApi workItems) {
        this.incidents = incidents;
        this.results = results;
        this.proposals = proposals;
        this.gates = gates;
        this.workItems = workItems;
    }

    @Override
    public DomainCommandResponse handle(PublishIncidentReportCommand command) {
        var found = incidents.findByWorkItem(command.workItemId()).orElse(null);
        if (found == null) {
            return DomainCommandResponse.successResponse(false);
        }
        // One transaction: the incident, its work item and its gate change together.
        incidents.exclusively(found.repository(), () -> {
            publish(incidents.findByWorkItem(command.workItemId()).orElseThrow(), command);
            return null;
        });
        return DomainCommandResponse.successResponse(true);
    }

    private void publish(Incident incident, PublishIncidentReportCommand command) {
        var proposal = incident.analysis().proposal();
        var workItem = new WorkItemId(command.workItemId());
        // A closed incident takes no agreement either.
        if (incident.state() == IncidentState.CLOSED) {
            return;
        }
        if (proposal != null && proposal.run().equals(command.runId())) {
            // Asked again after the gate. The event alone could be a repetition, so governance is asked.
            if (!proposal.requested() && gates.approved(proposal.gateId())) {
                incident.actionAgreed();
                incident.workDone();
                save(incident);
            }
            return;
        }
        if (command.runId().equals(incident.analysis().run())
                || incident.state() == IncidentState.ACTING
                || incident.state() == IncidentState.CLOSED) {
            return;
        }
        var written = results.incidentReport(workItem)
                .orElseThrow(() -> new IllegalStateException(
                        "Work item " + command.workItemId() + " has no incident report"));
        incident.reported(report(written), command.runId());
        var proposed = proposals.propose(incident, written.action(), command.runId());
        if (!proposed) {
            incident.workDone();
        }
        save(incident);
        if (proposed) {
            proposals.openGate(incident);
            workItems.awaitAction(workItem, new RunId(command.runId()));
        }
    }

    private void save(Incident incident) {
        if (!incidents.update(incident)) {
            throw new IllegalStateException("The incident changed while its report was published");
        }
    }

    private static Report report(IncidentReport written) {
        return new Report(
                written.summary(),
                written.conclusive(),
                written.candidates().stream()
                        .map(c -> new Report.Candidate(c.cause(), c.evidence()))
                        .toList(),
                written.affectedServices(),
                written.suspectChanges().stream()
                        .map(s -> new Report.Suspect(s.commit(), s.reason()))
                        .toList(),
                written.action(),
                written.tried());
    }
}
