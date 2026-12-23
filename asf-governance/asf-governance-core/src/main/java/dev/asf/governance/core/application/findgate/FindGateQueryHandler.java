package dev.asf.governance.core.application.findgate;

import dev.asf.governance.core.GateDetails;
import dev.asf.governance.core.GateReader;
import dev.asf.governance.core.domain.port.GateRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindGateQueryHandler extends DomainQueryHandler<FindGateQuery, GateDetails> {

    private final GateRepository gates;
    private final GateReader reader;

    public FindGateQueryHandler(GateRepository gates, GateReader reader) {
        this.gates = gates;
        this.reader = reader;
    }

    @Override
    public DomainQueryResponse<GateDetails> handle(FindGateQuery query) {
        return gates.find(query.gateId())
                .map(gate -> reader.show(gate, query.user()))
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
