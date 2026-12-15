package dev.asf.governance.core.application.finddecidablegates;

import dev.asf.governance.core.GateDetails;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.workmanagement.api.WorkItemApi;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindDecidableGatesQueryHandler
        extends DomainQueryHandler<FindDecidableGatesQuery, List<GateDetails>> {

    private final GateRepository gates;
    private final Approvers approvers;
    private final WorkItemApi workItems;

    public FindDecidableGatesQueryHandler(GateRepository gates, Approvers approvers, WorkItemApi workItems) {
        this.gates = gates;
        this.approvers = approvers;
        this.workItems = workItems;
    }

    @Override
    public DomainQueryResponse<List<GateDetails>> handle(FindDecidableGatesQuery query) {
        var roles = approvers.rolesOf(query.user());
        return DomainQueryResponse.sucessResponse(gates.findOpen().stream()
                .filter(gate -> gate.canDecide(query.user(), roles))
                .map(gate -> GateDetails.from(gate, workItems.find(gate.workItemId()).orElseThrow()))
                .toList());
    }
}
