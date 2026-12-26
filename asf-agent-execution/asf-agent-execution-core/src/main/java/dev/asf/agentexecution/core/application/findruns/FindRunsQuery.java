package dev.asf.agentexecution.core.application.findruns;

import dev.asf.agentexecution.core.RunFilter;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with a {@code RunPage}, newest first. {@code before} is the {@code next} of the page before, or null; the query
 * fails if it is none that a page gave.
 */
public class FindRunsQuery extends DomainQuery {

    private final RunFilter filter;
    private final String before;

    public FindRunsQuery(RunFilter filter, String before) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.filter = filter;
        this.before = before;
    }

    public RunFilter filter() {
        return filter;
    }

    public String before() {
        return before;
    }
}
