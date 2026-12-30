package dev.asf.changedelivery.core.application.findreleaserecord;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a {@code ReleaseRecord}. */
public class FindReleaseRecordQuery extends DomainQuery {

    private final String project;
    private final WorkItemId workItemId;

    public FindReleaseRecordQuery(String project, WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.workItemId = workItemId;
    }

    public String project() {
        return project;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
