package dev.asf.governance.core.application.findprovenancebycommit;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.governance.core.Provenance;
import dev.asf.governance.core.ProvenanceComposer;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/**
 * Finds the work item of the merge commit of a pull request, or of a commit that the factory pushed for it. A commit
 * that people pushed to the branch, and any other, is unknown.
 */
public class FindProvenanceByCommitQueryHandler
        extends DomainQueryHandler<FindProvenanceByCommitQuery, Provenance> {

    private final ChangeDeliveryApi delivery;
    private final ProvenanceComposer composer;

    public FindProvenanceByCommitQueryHandler(ChangeDeliveryApi delivery, ProvenanceComposer composer) {
        this.delivery = delivery;
        this.composer = composer;
    }

    @Override
    public DomainQueryResponse<Provenance> handle(FindProvenanceByCommitQuery query) {
        return delivery.findByCommit(query.commit())
                .flatMap(composer::of)
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
