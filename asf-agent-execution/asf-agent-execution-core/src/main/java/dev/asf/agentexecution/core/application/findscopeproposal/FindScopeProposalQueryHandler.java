package dev.asf.agentexecution.core.application.findscopeproposal;

import dev.asf.agentexecution.core.ScopeProposalDetails;
import dev.asf.agentexecution.core.StageReports;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindScopeProposalQueryHandler
        extends DomainQueryHandler<FindScopeProposalQuery, Optional<ScopeProposalDetails>> {

    private final StageReports reports;

    public FindScopeProposalQueryHandler(StageReports reports) {
        this.reports = reports;
    }

    @Override
    public DomainQueryResponse<Optional<ScopeProposalDetails>> handle(FindScopeProposalQuery query) {
        return DomainQueryResponse.sucessResponse(reports.scopeProposal(query.proposalId()));
    }
}
