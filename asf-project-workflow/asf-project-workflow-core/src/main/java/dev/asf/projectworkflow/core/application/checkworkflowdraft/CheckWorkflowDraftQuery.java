package dev.asf.projectworkflow.core.application.checkworkflowdraft;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code DraftCheckResult} of a draft. Stores nothing. */
public class CheckWorkflowDraftQuery extends DomainQuery {

    private final String name;

    public CheckWorkflowDraftQuery(String name) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.name = name;
    }

    public String name() {
        return name;
    }
}
