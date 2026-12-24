package dev.asf.projectworkflow.core.application.findproject;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code ProjectDetails} of a project, or fails if there is none that {@code user} has access to. */
public class FindProjectQuery extends DomainQuery {

    private final String key;
    private final String user;

    public FindProjectQuery(String key, String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
        this.user = user;
    }

    public String key() {
        return key;
    }

    public String user() {
        return user;
    }
}
