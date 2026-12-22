package dev.asf.changedelivery.core.application.findreview;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code ReviewDetails} of a work item, or fails for one that reviews no pull request. */
public class FindReviewQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindReviewQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
