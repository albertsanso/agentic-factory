package dev.asf.workmanagement.core.application.findrunningiteration;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code IterationSummary} of the iteration that is active or in review, or fails if there is none. */
public class FindRunningIterationQuery extends DomainQuery {

    private final String project;

    public FindRunningIterationQuery(String project) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
    }

    public String project() {
        return project;
    }
}
