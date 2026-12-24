package dev.asf.workmanagement.core.application.findrequirement;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code RequirementDetails}, or fails with a {@code PlanningRefusal}. */
public class FindRequirementQuery extends DomainQuery {

    private final String project;
    private final int number;
    private final String user;

    public FindRequirementQuery(String project, int number, String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.user = user;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public String user() {
        return user;
    }
}
