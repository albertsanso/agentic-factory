package dev.asf.governance.core.application.findprovenance;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.governance.core.Provenance;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/**
 * Finds the work item of the merge commit of a pull request, or of a commit that the factory pushed for it. A commit
 * that people pushed to the branch, and any other, is unknown.
 */
public class FindProvenanceByCommitQueryHandler
        extends DomainQueryHandler<FindProvenanceByCommitQuery, Provenance> {

    private final ChangeDeliveryApi delivery;
    private final FindProvenanceQueryHandler provenance;

    public FindProvenanceByCommitQueryHandler(ChangeDeliveryApi delivery, FindProvenanceQueryHandler provenance) {
        this.delivery = delivery;
        this.provenance = provenance;
    }

    @Override
    public DomainQueryResponse<Provenance> handle(FindProvenanceByCommitQuery query) {
        return delivery.findByCommit(query.commit())
                .map(workItemId -> provenance.handle(new FindProvenanceQuery(workItemId)))
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
