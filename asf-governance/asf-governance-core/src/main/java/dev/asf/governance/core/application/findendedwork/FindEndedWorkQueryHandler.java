package dev.asf.governance.core.application.findendedwork;

import dev.asf.governance.core.WorkEnd;
import dev.asf.governance.core.domain.port.AuditEntryRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindEndedWorkQueryHandler extends DomainQueryHandler<FindEndedWorkQuery, List<WorkEnd>> {

    private final AuditEntryRepository journal;

    public FindEndedWorkQueryHandler(AuditEntryRepository journal) {
        this.journal = journal;
    }

    @Override
    public DomainQueryResponse<List<WorkEnd>> handle(FindEndedWorkQuery query) {
        return DomainQueryResponse.sucessResponse(journal.workEnded(query.from(), query.until()));
    }
}
