package dev.asf.governance.core.application.findauditentries;

import dev.asf.governance.core.AuditEntryDetails;
import dev.asf.governance.core.domain.port.AuditEntryRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindAuditEntriesQueryHandler extends DomainQueryHandler<FindAuditEntriesQuery, List<AuditEntryDetails>> {

    private final AuditEntryRepository journal;

    public FindAuditEntriesQueryHandler(AuditEntryRepository journal) {
        this.journal = journal;
    }

    @Override
    public DomainQueryResponse<List<AuditEntryDetails>> handle(FindAuditEntriesQuery query) {
        return DomainQueryResponse.sucessResponse(journal.read(query.workItemId(), query.afterSeq(), query.limit()).stream()
                .map(AuditEntryDetails::of)
                .toList());
    }
}
