package dev.asf.governance.core.application.findmergesample;

import dev.asf.governance.core.MergeSampleDetails;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.governance.core.domain.port.MergeSampleRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindMergeSampleQueryHandler extends DomainQueryHandler<FindMergeSampleQuery, MergeSampleDetails> {

    private final MergeSampleRepository samples;
    private final Approvers approvers;

    public FindMergeSampleQueryHandler(MergeSampleRepository samples, Approvers approvers) {
        this.samples = samples;
        this.approvers = approvers;
    }

    @Override
    public DomainQueryResponse<MergeSampleDetails> handle(FindMergeSampleQuery query) {
        return samples.find(query.workItemId())
                .map(sample -> MergeSampleDetails.of(
                        sample, query.user(), approvers.rolesOf(query.user(), query.workItemId())))
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
