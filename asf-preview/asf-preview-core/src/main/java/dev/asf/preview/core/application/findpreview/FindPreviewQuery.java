package dev.asf.preview.core.application.findpreview;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** The preview of a work item; answers with {@code PreviewDetails}, or without success if there is no such work item. */
public class FindPreviewQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindPreviewQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
