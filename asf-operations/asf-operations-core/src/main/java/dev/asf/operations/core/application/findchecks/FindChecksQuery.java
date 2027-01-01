package dev.asf.operations.core.application.findchecks;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the latest checks that a person may see; {@code repository} may be null. */
public class FindChecksQuery extends DomainQuery {

    private final String person;
    private final String repository;

    public FindChecksQuery(String person, String repository) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.person = person;
        this.repository = repository;
    }

    public String person() {
        return person;
    }

    public String repository() {
        return repository;
    }
}
