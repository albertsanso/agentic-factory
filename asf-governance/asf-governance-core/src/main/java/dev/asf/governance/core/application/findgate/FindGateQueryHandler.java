package dev.asf.governance.core.application.findgate;

import dev.asf.governance.core.GateDetails;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.workmanagement.api.WorkItemApi;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindGateQueryHandler extends DomainQueryHandler<FindGateQuery, GateDetails> {

    private final GateRepository gates;
    private final WorkItemApi workItems;

    public FindGateQueryHandler(GateRepository gates, WorkItemApi workItems) {
        this.gates = gates;
        this.workItems = workItems;
    }

    @Override
    public DomainQueryResponse<GateDetails> handle(FindGateQuery query) {
        return gates.find(query.gateId())
                .map(gate -> GateDetails.from(gate, workItems.find(gate.workItemId()).orElseThrow()))
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
