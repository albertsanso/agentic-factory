package dev.asf.projectworkflow.core.application.findprojectaccess;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code ProjectAccess} of a user. */
public class FindProjectAccessQuery extends DomainQuery {

    private final String user;

    public FindProjectAccessQuery(String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.user = user;
    }

    public String user() {
        return user;
    }
}
