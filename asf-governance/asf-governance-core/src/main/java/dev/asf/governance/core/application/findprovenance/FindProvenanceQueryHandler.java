package dev.asf.governance.core.application.findprovenance;

import dev.asf.governance.core.Provenance;
import dev.asf.governance.core.ProvenanceComposer;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindProvenanceQueryHandler extends DomainQueryHandler<FindProvenanceQuery, Provenance> {

    private final ProvenanceComposer composer;

    public FindProvenanceQueryHandler(ProvenanceComposer composer) {
        this.composer = composer;
    }

    @Override
    public DomainQueryResponse<Provenance> handle(FindProvenanceQuery query) {
        return composer.of(query.workItemId())
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
