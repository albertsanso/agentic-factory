package dev.asf.governance.core.application.findmergereviews;

import dev.asf.governance.core.domain.model.MergeSample;
import dev.asf.governance.core.domain.model.MergeSampleState;
import dev.asf.governance.core.domain.port.MergeSampleRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Map;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindMergeReviewsQueryHandler
        extends DomainQueryHandler<FindMergeReviewsQuery, Map<WorkItemId, MergeSampleState>> {

    private final MergeSampleRepository samples;

    public FindMergeReviewsQueryHandler(MergeSampleRepository samples) {
        this.samples = samples;
    }

    @Override
    public DomainQueryResponse<Map<WorkItemId, MergeSampleState>> handle(FindMergeReviewsQuery query) {
        return DomainQueryResponse.sucessResponse(samples.findAll(query.workItemIds()).stream()
                .collect(Collectors.toMap(MergeSample::workItemId, MergeSample::state)));
    }
}
