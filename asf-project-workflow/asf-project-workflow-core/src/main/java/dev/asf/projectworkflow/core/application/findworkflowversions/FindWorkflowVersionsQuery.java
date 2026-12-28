package dev.asf.projectworkflow.core.application.findworkflowversions;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the versions that operators and auditors look at. */
public class FindWorkflowVersionsQuery extends DomainQuery {

    public FindWorkflowVersionsQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
