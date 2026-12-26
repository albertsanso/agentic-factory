package dev.asf.knowledge.core.application.findworkitemrecords;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with the {@link dev.asf.knowledge.core.ArtifactDetails} of every artifact of any of the types of a work item,
 * oldest first, without reading their content.
 */
public class FindWorkItemRecordsQuery extends DomainQuery {

    private final WorkItemId workItemId;
    private final List<String> types;

    public FindWorkItemRecordsQuery(WorkItemId workItemId, List<String> types) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.types = List.copyOf(types);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public List<String> types() {
        return types;
    }
}
