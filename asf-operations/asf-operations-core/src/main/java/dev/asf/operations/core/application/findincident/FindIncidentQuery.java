package dev.asf.operations.core.application.findincident;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with one {@code IncidentDetails}; fails as for an unknown one for who may not see it. */
public class FindIncidentQuery extends DomainQuery {

    private final String person;
    private final UUID incidentId;

    public FindIncidentQuery(String person, UUID incidentId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.person = person;
        this.incidentId = incidentId;
    }

    public String person() {
        return person;
    }

    public UUID incidentId() {
        return incidentId;
    }
}
