package dev.asf.workmanagement.core.application.findrecentwork;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the IDs of the work items of a workflow that ended last, the last one first. */
public class FindRecentWorkQuery extends DomainQuery {

    private final String workflow;
    private final Instant since;
    private final int limit;

    public FindRecentWorkQuery(String workflow, Instant since, int limit) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workflow = workflow;
        this.since = since;
        this.limit = limit;
    }

    public String workflow() {
        return workflow;
    }

    public Instant since() {
        return since;
    }

    public int limit() {
        return limit;
    }
}
