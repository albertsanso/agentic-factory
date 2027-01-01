package dev.asf.governance.core.application.findmergesample;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code MergeSampleDetails} of a work item as {@code user} reads it, or fails if the factory did not merge it. */
public class FindMergeSampleQuery extends DomainQuery {

    private final WorkItemId workItemId;
    private final String user;

    public FindMergeSampleQuery(WorkItemId workItemId, String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.user = user;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String user() {
        return user;
    }
}
