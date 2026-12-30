package dev.asf.changedelivery.core.application.findauditpackfile;

import dev.asf.changedelivery.core.domain.port.AuditPackRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindAuditPackFileQueryHandler extends DomainQueryHandler<FindAuditPackFileQuery, byte[]> {

    private final AuditPackRepository packs;

    public FindAuditPackFileQueryHandler(AuditPackRepository packs) {
        this.packs = packs;
    }

    @Override
    public DomainQueryResponse<byte[]> handle(FindAuditPackFileQuery query) {
        return packs.read(query.pack(), query.name())
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
