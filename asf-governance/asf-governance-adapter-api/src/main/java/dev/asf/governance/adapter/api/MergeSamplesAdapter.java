package dev.asf.governance.adapter.api;

import dev.asf.governance.api.MergeReview;
import dev.asf.governance.api.MergeSamples;
import dev.asf.governance.core.MergeSampleDetails;
import dev.asf.governance.core.application.findmergereviews.FindMergeReviewsQuery;
import dev.asf.governance.core.application.findmergesamples.FindMergeSamplesQuery;
import dev.asf.governance.core.domain.model.MergeSampleState;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link MergeSamples} to other contexts in the same process. */
public class MergeSamplesAdapter implements MergeSamples {

    private final QueryBus queries;

    public MergeSamplesAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public Map<WorkItemId, MergeReview> of(Collection<WorkItemId> workItemIds) {
        DomainQueryResponse<Map<WorkItemId, MergeSampleState>> response =
                queries.push(new FindMergeReviewsQuery(workItemIds));
        return response.getResponse().entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> MergeReview.valueOf(entry.getValue().name())));
    }

    @Override
    public List<Pending> waitingFor(String user) {
        DomainQueryResponse<List<MergeSampleDetails>> response = queries.push(new FindMergeSamplesQuery(user));
        return response.getResponse().stream()
                .filter(MergeSampleDetails::decidable)
                .map(sample -> new Pending(sample.workItemId(), sample.mergedAt()))
                .toList();
    }
}
