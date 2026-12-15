package dev.asf.governance.core.application.findworkitemgates;

import dev.asf.governance.core.GateDetails;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.workmanagement.api.WorkItemApi;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Fails if there is no such work item. */
public class FindWorkItemGatesQueryHandler
        extends DomainQueryHandler<FindWorkItemGatesQuery, List<GateDetails>> {

    private final GateRepository gates;
    private final WorkItemApi workItems;

    public FindWorkItemGatesQueryHandler(GateRepository gates, WorkItemApi workItems) {
        this.gates = gates;
        this.workItems = workItems;
    }

    @Override
    public DomainQueryResponse<List<GateDetails>> handle(FindWorkItemGatesQuery query) {
        return workItems.find(query.workItemId())
                .map(workItem -> gates.findByWorkItem(query.workItemId()).stream()
                        .map(gate -> GateDetails.from(gate, workItem))
                        .toList())
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
