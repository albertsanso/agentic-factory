package dev.asf.operations.core.application.publishincidentreport;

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

    public PublishIncidentReportCommandHandler(IncidentRepository incidents, StageResults results) {
        this.incidents = incidents;
        this.results = results;
    }

    @Override
    public DomainCommandResponse handle(PublishIncidentReportCommand command) {
        var incident = incidents.findByWorkItem(command.workItemId()).orElse(null);
        if (incident == null) {
            return DomainCommandResponse.successResponse(false);
        }
        if (incident.state() == IncidentState.ANALYSING) {
            var written = results.incidentReport(new WorkItemId(command.workItemId()))
                    .orElseThrow(() -> new IllegalStateException(
                            "Work item " + command.workItemId() + " has no incident report"));
            incident.reported(report(written), written.runId().value());
            if (!incidents.update(incident)) {
                throw new IllegalStateException("The incident changed while its report was published");
            }
        }
        return DomainCommandResponse.successResponse(true);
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
