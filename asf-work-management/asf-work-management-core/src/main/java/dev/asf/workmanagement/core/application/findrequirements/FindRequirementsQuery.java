package dev.asf.workmanagement.core.application.findrequirements;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code BacklogView} of a project, or fails with a {@code PlanningRefusal}. */
public class FindRequirementsQuery extends DomainQuery {

    private final String project;
    private final String user;

    public FindRequirementsQuery(String project, String user) {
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
