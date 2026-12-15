package dev.asf.changedelivery.core.application.findpullrequest;

import dev.asf.changedelivery.core.PullRequestDetails;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindPullRequestQueryHandler extends DomainQueryHandler<FindPullRequestQuery, PullRequestDetails> {

    private final ChangeSetRepository changeSets;

    public FindPullRequestQueryHandler(ChangeSetRepository changeSets) {
        this.changeSets = changeSets;
    }

    @Override
    public DomainQueryResponse<PullRequestDetails> handle(FindPullRequestQuery query) {
        return changeSets
                .find(query.workItemId())
                .map(PullRequestDetails::from)
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
