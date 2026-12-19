package dev.asf.governance.core.application.findprovenance;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a {@code Provenance}, or fails if there is no such work item. */
public class FindProvenanceQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindProvenanceQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
