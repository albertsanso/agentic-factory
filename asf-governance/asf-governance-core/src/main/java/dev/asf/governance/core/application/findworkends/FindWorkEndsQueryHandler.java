package dev.asf.governance.core.application.findworkends;

import dev.asf.governance.core.WorkEnd;
import dev.asf.governance.core.domain.port.AuditEntryRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindWorkEndsQueryHandler extends DomainQueryHandler<FindWorkEndsQuery, List<WorkEnd>> {

    private final AuditEntryRepository journal;

    public FindWorkEndsQueryHandler(AuditEntryRepository journal) {
        this.journal = journal;
    }

    @Override
    public DomainQueryResponse<List<WorkEnd>> handle(FindWorkEndsQuery query) {
        return DomainQueryResponse.sucessResponse(
                query.workItemIds().isEmpty() ? List.of() : journal.workEnded(query.workItemIds()));
    }
}
