package dev.asf.operations.core.application.findincidents;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the newest {@code IncidentDetails} that the person may see, of one repository or, if null, of all. */
public class FindIncidentsQuery extends DomainQuery {

    private final String person;
    private final String repository;

    public FindIncidentsQuery(String person, String repository) {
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
