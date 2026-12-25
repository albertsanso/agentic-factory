package dev.asf.governance.core.application.findreworkrounds;

import dev.asf.governance.core.domain.port.AuditEntryRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Map;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindReworkRoundsQueryHandler extends DomainQueryHandler<FindReworkRoundsQuery, Map<WorkItemId, Integer>> {

    private final AuditEntryRepository journal;

    public FindReworkRoundsQueryHandler(AuditEntryRepository journal) {
        this.journal = journal;
    }

    @Override
    public DomainQueryResponse<Map<WorkItemId, Integer>> handle(FindReworkRoundsQuery query) {
        return DomainQueryResponse.sucessResponse(
                query.workItemIds().isEmpty() ? Map.of() : journal.reworkRounds(query.workItemIds()));
    }
}
