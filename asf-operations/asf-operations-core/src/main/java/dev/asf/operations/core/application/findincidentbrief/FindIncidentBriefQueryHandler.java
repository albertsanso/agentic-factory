package dev.asf.operations.core.application.findincidentbrief;

import dev.asf.operations.core.IncidentDetails;
import dev.asf.operations.core.domain.port.IncidentRepository;
import dev.asf.workmanagement.api.WorkItemApi;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindIncidentBriefQueryHandler extends DomainQueryHandler<FindIncidentBriefQuery, IncidentDetails> {

    private final IncidentRepository incidents;
    private final WorkItemApi workItems;

    public FindIncidentBriefQueryHandler(IncidentRepository incidents, WorkItemApi workItems) {
        this.incidents = incidents;
        this.workItems = workItems;
    }

    @Override
    public DomainQueryResponse<IncidentDetails> handle(FindIncidentBriefQuery query) {
        return DomainQueryResponse.sucessResponse(incidents.findByWorkItem(query.workItemId())
                .map(incident -> IncidentDetails.of(incident, workItems, false))
                .orElse(null));
    }
}
