package dev.asf.workmanagement.core.application.findscopeapprovals;

import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.IterationReader;
import dev.asf.workmanagement.core.ScopeApproval;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindScopeApprovalsQueryHandler extends DomainQueryHandler<FindScopeApprovalsQuery, List<ScopeApproval>> {

    private final IterationReader reader;
    private final Backlogs backlogs;

    public FindScopeApprovalsQueryHandler(IterationReader reader, Backlogs backlogs) {
        this.reader = reader;
        this.backlogs = backlogs;
    }

    @Override
    public DomainQueryResponse<List<ScopeApproval>> handle(FindScopeApprovalsQuery query) {
        return DomainQueryResponse.sucessResponse(reader.approvals(query.user(), backlogs));
    }
}
