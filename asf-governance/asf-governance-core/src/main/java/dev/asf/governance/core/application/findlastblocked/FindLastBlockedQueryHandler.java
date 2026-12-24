package dev.asf.governance.core.application.findlastblocked;

import dev.asf.governance.core.domain.port.AuditEntryRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Map;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindLastBlockedQueryHandler
        extends DomainQueryHandler<FindLastBlockedQuery, Map<WorkItemId, Instant>> {

    private final AuditEntryRepository journal;

    public FindLastBlockedQueryHandler(AuditEntryRepository journal) {
        this.journal = journal;
    }

    @Override
    public DomainQueryResponse<Map<WorkItemId, Instant>> handle(FindLastBlockedQuery query) {
        return DomainQueryResponse.sucessResponse(
                query.workItemIds().isEmpty() ? Map.of() : journal.lastBlocked(query.workItemIds()));
    }
}
