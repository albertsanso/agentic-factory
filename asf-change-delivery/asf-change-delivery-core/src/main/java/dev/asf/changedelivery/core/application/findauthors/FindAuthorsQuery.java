package dev.asf.changedelivery.core.application.findauthors;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the authors of the commits that people pushed to the branch of a work item, sorted. */
public class FindAuthorsQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindAuthorsQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
