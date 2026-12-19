package dev.asf.projectworkflow.core.application.findcurrentworkflow;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code WorkflowDefinition} that new work starts with. */
public class FindCurrentWorkflowQuery extends DomainQuery {

    public FindCurrentWorkflowQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
