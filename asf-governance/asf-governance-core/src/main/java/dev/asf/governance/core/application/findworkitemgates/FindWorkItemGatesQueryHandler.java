package dev.asf.governance.core.application.findworkitemgates;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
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
    private final ChangeDeliveryApi delivery;

    public FindWorkItemGatesQueryHandler(GateRepository gates, WorkItemApi workItems, ChangeDeliveryApi delivery) {
        this.gates = gates;
        this.workItems = workItems;
        this.delivery = delivery;
    }

    @Override
    public DomainQueryResponse<List<GateDetails>> handle(FindWorkItemGatesQuery query) {
        return workItems.find(query.workItemId())
                .map(workItem -> gates.findByWorkItem(query.workItemId()).stream()
                        .map(gate -> GateDetails.from(gate, workItem).withAuthors(delivery.authors(query.workItemId())))
                        .toList())
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
