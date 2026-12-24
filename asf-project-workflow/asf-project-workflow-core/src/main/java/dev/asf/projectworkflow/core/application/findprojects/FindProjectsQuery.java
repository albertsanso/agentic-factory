package dev.asf.projectworkflow.core.application.findprojects;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code ProjectsOverview} of a user. */
public class FindProjectsQuery extends DomainQuery {

    private final String user;

    public FindProjectsQuery(String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.user = user;
    }

    public String user() {
        return user;
    }
}
