package dev.asf.governance.core.application.findworkitemgates;

import dev.asf.governance.core.GateDetails;
import dev.asf.governance.core.GateReader;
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
    private final GateReader reader;

    public FindWorkItemGatesQueryHandler(GateRepository gates, WorkItemApi workItems, GateReader reader) {
        this.gates = gates;
        this.workItems = workItems;
        this.reader = reader;
    }

    @Override
    public DomainQueryResponse<List<GateDetails>> handle(FindWorkItemGatesQuery query) {
        if (workItems.find(query.workItemId()).isEmpty()) {
            return DomainQueryResponse.failResponse(null);
        }
        return DomainQueryResponse.sucessResponse(gates.findByWorkItem(query.workItemId()).stream()
                .map(gate -> reader.show(gate, query.user()))
                .toList());
    }
}
