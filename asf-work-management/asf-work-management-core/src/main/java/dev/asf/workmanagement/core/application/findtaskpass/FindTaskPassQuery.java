package dev.asf.workmanagement.core.application.findtaskpass;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers whether a pass through a stage with tasks works on them, and not on the change as a whole. */
public class FindTaskPassQuery extends DomainQuery {

    private final WorkItemId workItemId;
    private final RunId pass;

    public FindTaskPassQuery(WorkItemId workItemId, RunId pass) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.pass = pass;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public RunId pass() {
        return pass;
    }
}
