package dev.asf.governance.core.application.findendedwork;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code WorkEnd}s at or after {@code from} and before {@code until}, oldest first. */
public class FindEndedWorkQuery extends DomainQuery {

    private final Instant from;
    private final Instant until;

    public FindEndedWorkQuery(Instant from, Instant until) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.from = from;
        this.until = until;
    }

    public Instant from() {
        return from;
    }

    public Instant until() {
        return until;
    }
}
