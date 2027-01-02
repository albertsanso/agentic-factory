package dev.asf.operations.core.application.findrunbooks;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code RunbookDetails} that the person may see. */
public class FindRunbooksQuery extends DomainQuery {

    private final String person;

    public FindRunbooksQuery(String person) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.person = person;
    }

    public String person() {
        return person;
    }
}
