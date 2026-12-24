package dev.asf.workmanagement.adapter.api;

import dev.asf.workmanagement.api.IterationApi;
import dev.asf.workmanagement.core.IterationSummary;
import dev.asf.workmanagement.core.application.findrunningiteration.FindRunningIterationQuery;
import dev.asf.workmanagement.core.domain.model.IterationStatus;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.application.findproposalcandidates.FindProposalCandidatesQuery;
import dev.asf.workmanagement.core.domain.model.ProposalCandidate;
import java.util.List;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link IterationApi} to other contexts in the same process. */
public class IterationApiAdapter implements IterationApi {

    private final QueryBus queries;

    public IterationApiAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public List<Candidate> candidates(WorkItemId proposalId) {
        DomainQueryResponse<List<ProposalCandidate>> response =
                queries.push(new FindProposalCandidatesQuery(proposalId));
        return response.getResponse().stream()
                .map(one -> new Candidate(one.requirement(), one.criteria(), one.open(), one.split()))
                .toList();
    }

    @Override
    public Optional<RunningIteration> running(String project) {
        DomainQueryResponse<IterationSummary> response = queries.push(new FindRunningIterationQuery(project));
        if (!response.isSuccess()) {
            return Optional.empty();
        }
        var iteration = response.getResponse();
        return Optional.of(new RunningIteration(
                iteration.number(), iteration.endsAt(), iteration.status() == IterationStatus.IN_REVIEW));
    }
}
