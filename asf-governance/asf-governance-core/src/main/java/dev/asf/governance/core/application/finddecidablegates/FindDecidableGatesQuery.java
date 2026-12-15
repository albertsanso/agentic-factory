package dev.asf.governance.core.application.finddecidablegates;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code GateDetails} of the open gates that {@code user} can decide now, oldest first. */
public class FindDecidableGatesQuery extends DomainQuery {

    private final String user;

    public FindDecidableGatesQuery(String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.user = user;
    }

    public String user() {
        return user;
    }
}
