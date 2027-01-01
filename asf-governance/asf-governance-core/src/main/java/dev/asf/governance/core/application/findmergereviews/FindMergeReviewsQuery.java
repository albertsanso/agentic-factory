package dev.asf.governance.core.application.findmergereviews;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code MergeReview} of each of these work items whose change the factory merged, in one lookup. */
public class FindMergeReviewsQuery extends DomainQuery {

    private final Collection<WorkItemId> workItemIds;

    public FindMergeReviewsQuery(Collection<WorkItemId> workItemIds) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemIds = workItemIds;
    }

    public Collection<WorkItemId> workItemIds() {
        return workItemIds;
    }
}
