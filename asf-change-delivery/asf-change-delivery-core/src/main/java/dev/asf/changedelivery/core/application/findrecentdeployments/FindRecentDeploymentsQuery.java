package dev.asf.changedelivery.core.application.findrecentdeployments;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code DeployedChange}s to production of a repository since a time, or the last one before it, newest first. */
public class FindRecentDeploymentsQuery extends DomainQuery {

    private final String repository;
    private final Instant since;
    private final Instant until;

    public FindRecentDeploymentsQuery(String repository, Instant since, Instant until) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.repository = repository;
        this.since = since;
        this.until = until;
    }

    public String repository() {
        return repository;
    }

    public Instant since() {
        return since;
    }

    public Instant until() {
        return until;
    }
}
