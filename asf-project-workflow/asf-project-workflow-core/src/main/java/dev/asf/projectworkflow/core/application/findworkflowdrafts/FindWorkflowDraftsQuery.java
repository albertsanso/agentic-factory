package dev.asf.projectworkflow.core.application.findworkflowdrafts;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the drafts, by name. */
public class FindWorkflowDraftsQuery extends DomainQuery {

    public FindWorkflowDraftsQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
