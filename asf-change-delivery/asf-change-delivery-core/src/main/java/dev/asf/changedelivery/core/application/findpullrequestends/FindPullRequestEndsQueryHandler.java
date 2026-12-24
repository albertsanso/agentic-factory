package dev.asf.changedelivery.core.application.findpullrequestends;

import dev.asf.changedelivery.core.PullRequestEnd;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindPullRequestEndsQueryHandler
        extends DomainQueryHandler<FindPullRequestEndsQuery, List<PullRequestEnd>> {

    private final ChangeSetRepository changeSets;

    public FindPullRequestEndsQueryHandler(ChangeSetRepository changeSets) {
        this.changeSets = changeSets;
    }

    @Override
    public DomainQueryResponse<List<PullRequestEnd>> handle(FindPullRequestEndsQuery query) {
        return DomainQueryResponse.sucessResponse(
                query.workItemIds().isEmpty() ? List.of() : changeSets.ends(query.workItemIds()));
    }
}
