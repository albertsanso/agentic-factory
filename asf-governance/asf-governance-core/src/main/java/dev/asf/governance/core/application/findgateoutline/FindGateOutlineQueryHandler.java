package dev.asf.governance.core.application.findgateoutline;

import dev.asf.governance.core.GateOutline;
import dev.asf.governance.core.domain.port.GateRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindGateOutlineQueryHandler extends DomainQueryHandler<FindGateOutlineQuery, GateOutline> {

    private final GateRepository gates;

    public FindGateOutlineQueryHandler(GateRepository gates) {
        this.gates = gates;
    }

    @Override
    public DomainQueryResponse<GateOutline> handle(FindGateOutlineQuery query) {
        return gates.find(query.gateId())
                .map(GateOutline::of)
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
