package dev.asf.workmanagement.core.application.findproposalcandidates;

import dev.asf.workmanagement.core.domain.model.Proposal;
import dev.asf.workmanagement.core.domain.model.ProposalCandidate;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindProposalCandidatesQueryHandler extends DomainQueryHandler<FindProposalCandidatesQuery, List<ProposalCandidate>> {

    private final IterationRepository iterations;

    public FindProposalCandidatesQueryHandler(IterationRepository iterations) {
        this.iterations = iterations;
    }

    @Override
    public DomainQueryResponse<List<ProposalCandidate>> handle(FindProposalCandidatesQuery query) {
        return DomainQueryResponse.sucessResponse(iterations
                .findProposal(query.proposalId())
                .map(Proposal::candidates)
                .orElse(List.of()));
    }
}
