package dev.asf.changedelivery.core.application.findbranchhead;

import dev.asf.changedelivery.core.BranchHead;
import dev.asf.changedelivery.core.domain.model.ChangeSetStatus;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindBranchHeadQueryHandler extends DomainQueryHandler<FindBranchHeadQuery, BranchHead> {

    private final ChangeSetRepository changeSets;

    public FindBranchHeadQueryHandler(ChangeSetRepository changeSets) {
        this.changeSets = changeSets;
    }

    @Override
    public DomainQueryResponse<BranchHead> handle(FindBranchHeadQuery query) {
        var changeSet = changeSets.find(query.workItemId())
                .filter(c -> c.number() != null && c.isFollowed() && c.head() != null);
        return changeSet
                .map(c -> DomainQueryResponse.sucessResponse(
                        new BranchHead(c.head(), c.head().equals(c.follow().deliveredHead()))))
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
