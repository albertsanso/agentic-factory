package dev.asf.operations.core.application.findincidents;

import dev.asf.operations.core.IncidentDetails;
import dev.asf.operations.core.OnCall;
import dev.asf.operations.core.domain.port.IncidentRepository;
import dev.asf.operations.core.domain.port.RepositoryNames;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.api.WorkItemApi;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindIncidentsQueryHandler extends DomainQueryHandler<FindIncidentsQuery, List<IncidentDetails>> {

    private static final int LIMIT = 100;

    private final IncidentRepository incidents;
    private final RepositoryNames repositories;
    private final Projects projects;
    private final WorkItemApi workItems;

    public FindIncidentsQueryHandler(
            IncidentRepository incidents, RepositoryNames repositories, Projects projects, WorkItemApi workItems) {
        this.incidents = incidents;
        this.repositories = repositories;
        this.projects = projects;
        this.workItems = workItems;
    }

    @Override
    public DomainQueryResponse<List<IncidentDetails>> handle(FindIncidentsQuery query) {
        var access = projects.accessOf(query.person());
        var visible = repositories.all().stream()
                .filter(name -> query.repository() == null || name.equals(query.repository()))
                .filter(name -> access.allows(projects.ofRepository(name).key()))
                .toList();
        return DomainQueryResponse.sucessResponse(incidents.latest(visible, LIMIT).stream()
                .map(incident -> IncidentDetails.of(
                        incident,
                        workItems,
                        OnCall.is(projects, query.person(), projects.ofRepository(incident.repository()).key())))
                .toList());
    }
}
