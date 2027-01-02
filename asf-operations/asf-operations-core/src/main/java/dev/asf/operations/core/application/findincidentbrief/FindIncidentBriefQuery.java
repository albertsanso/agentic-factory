package dev.asf.operations.core.application.findincidentbrief;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code Incident} that a work item analyses, as its agent is told of it, or null. */
public class FindIncidentBriefQuery extends DomainQuery {

    private final UUID workItemId;

    public FindIncidentBriefQuery(UUID workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public UUID workItemId() {
        return workItemId;
    }
}
