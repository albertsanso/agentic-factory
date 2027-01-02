package dev.asf.operations.core.application.findactionoutcome;

import dev.asf.operations.core.ActionDetails;
import dev.asf.operations.core.domain.model.ActionExecution.State;
import dev.asf.operations.core.domain.port.IncidentRepository;
import dev.asf.projectworkflow.api.Projects;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindActionOutcomeQueryHandler extends DomainQueryHandler<FindActionOutcomeQuery, ActionDetails> {

    private static final String ON_CALL = "on-call";

    private final IncidentRepository incidents;
    private final Projects projects;

    public FindActionOutcomeQueryHandler(IncidentRepository incidents, Projects projects) {
        this.incidents = incidents;
        this.projects = projects;
    }

    @Override
    public DomainQueryResponse<ActionDetails> handle(FindActionOutcomeQuery query) {
        var incident = incidents.find(query.incidentId()).orElse(null);
        var execution = incident == null ? null : incident.analysis().execution();
        if (execution == null || execution.state() != State.FAILED && execution.state() != State.UNKNOWN) {
            return DomainQueryResponse.failResponse(null);
        }
        var project = projects.ofRepository(incident.repository()).key();
        return DomainQueryResponse.sucessResponse(new ActionDetails(
                incident.repository(),
                project,
                incident.analysis().proposal().title(),
                execution.state().name(),
                query.users().stream()
                        .filter(user -> projects.approverRolesOf(user, project).contains(ON_CALL))
                        .collect(Collectors.toSet())));
    }
}
