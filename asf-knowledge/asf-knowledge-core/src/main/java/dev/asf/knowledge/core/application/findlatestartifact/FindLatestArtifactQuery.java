package dev.asf.knowledge.core.application.findlatestartifact;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with the newest {@link dev.asf.knowledge.core.StoredArtifact} of a type across the stages of a work item,
 * or fails. Without {@code withContent} its content is null.
 */
public class FindLatestArtifactQuery extends DomainQuery {

    private final WorkItemId workItemId;
    private final String type;
    private final boolean withContent;

    public FindLatestArtifactQuery(WorkItemId workItemId, String type, boolean withContent) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.type = type;
        this.withContent = withContent;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String type() {
        return type;
    }

    public boolean withContent() {
        return withContent;
    }
}
