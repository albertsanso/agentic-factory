package dev.asf.governance.core.application.findworkitemofgate;

import dev.asf.governance.core.domain.model.Gate;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.platform.kernel.WorkItemId;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindWorkItemOfGateQueryHandler extends DomainQueryHandler<FindWorkItemOfGateQuery, WorkItemId> {

    private final GateRepository gates;

    public FindWorkItemOfGateQueryHandler(GateRepository gates) {
        this.gates = gates;
    }

    @Override
    public DomainQueryResponse<WorkItemId> handle(FindWorkItemOfGateQuery query) {
        return gates.find(query.gateId())
                .map(Gate::workItemId)
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
