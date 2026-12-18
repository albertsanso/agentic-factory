package dev.asf.knowledge.core.application.findartifactversions;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with every {@link dev.asf.knowledge.core.domain.model.Artifact} of one stage and type, oldest first. */
public class FindArtifactVersionsQuery extends DomainQuery {

    private final WorkItemId workItemId;
    private final String stage;
    private final String type;

    public FindArtifactVersionsQuery(WorkItemId workItemId, String stage, String type) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.stage = stage;
        this.type = type;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }

    public String type() {
        return type;
    }
}
