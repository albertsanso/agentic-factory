package dev.asf.operations.core.application.findincident;

import dev.asf.operations.core.IncidentDetails;
import dev.asf.operations.core.OnCall;
import dev.asf.operations.core.domain.port.IncidentRepository;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.api.WorkItemApi;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindIncidentQueryHandler extends DomainQueryHandler<FindIncidentQuery, IncidentDetails> {

    private final IncidentRepository incidents;
    private final Projects projects;
    private final WorkItemApi workItems;

    public FindIncidentQueryHandler(IncidentRepository incidents, Projects projects, WorkItemApi workItems) {
        this.incidents = incidents;
        this.projects = projects;
        this.workItems = workItems;
    }

    @Override
    public DomainQueryResponse<IncidentDetails> handle(FindIncidentQuery query) {
        var access = projects.accessOf(query.person());
        return incidents.find(query.incidentId())
                .filter(incident -> access.allows(projects.ofRepository(incident.repository()).key()))
                .map(incident -> DomainQueryResponse.sucessResponse(IncidentDetails.of(
                        incident,
                        workItems,
                        OnCall.is(projects, query.person(), projects.ofRepository(incident.repository()).key()))))
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
