package dev.asf.workmanagement.core.application.finditerations;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code IterationsView} of a project, or fails with a {@code PlanningRefusal}. */
public class FindIterationsQuery extends DomainQuery {

    private final String project;
    private final String user;

    public FindIterationsQuery(String project, String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.user = user;
    }

    public String project() {
        return project;
    }

    public String user() {
        return user;
    }
}
