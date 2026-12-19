package dev.asf.governance.core.application.findauditentries;

import dev.asf.governance.core.domain.model.StoredAuditEntry;
import dev.asf.governance.core.domain.port.AuditEntryRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindAuditEntriesQueryHandler extends DomainQueryHandler<FindAuditEntriesQuery, List<StoredAuditEntry>> {

    private final AuditEntryRepository journal;

    public FindAuditEntriesQueryHandler(AuditEntryRepository journal) {
        this.journal = journal;
    }

    @Override
    public DomainQueryResponse<List<StoredAuditEntry>> handle(FindAuditEntriesQuery query) {
        return DomainQueryResponse.sucessResponse(journal.read(query.workItemId(), query.afterSeq(), query.limit()));
    }
}
