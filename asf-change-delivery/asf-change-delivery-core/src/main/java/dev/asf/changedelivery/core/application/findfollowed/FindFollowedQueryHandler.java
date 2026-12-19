package dev.asf.changedelivery.core.application.findfollowed;

import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindFollowedQueryHandler extends DomainQueryHandler<FindFollowedQuery, List<WorkItemId>> {

    private final ChangeSetRepository changeSets;

    public FindFollowedQueryHandler(ChangeSetRepository changeSets) {
        this.changeSets = changeSets;
    }

    @Override
    public DomainQueryResponse<List<WorkItemId>> handle(FindFollowedQuery query) {
        return DomainQueryResponse.sucessResponse(changeSets.findFollowed());
    }
}
