package dev.asf.projectworkflow.core.application.findworkflowdraft;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code WorkflowDraftDetails} of a workflow, or fails if there is no draft. */
public class FindWorkflowDraftQuery extends DomainQuery {

    private final String name;

    public FindWorkflowDraftQuery(String name) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.name = name;
    }

    public String name() {
        return name;
    }
}
