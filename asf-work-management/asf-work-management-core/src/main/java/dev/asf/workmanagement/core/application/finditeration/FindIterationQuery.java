package dev.asf.workmanagement.core.application.finditeration;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code IterationDetails}, or fails with a {@code PlanningRefusal}. */
public class FindIterationQuery extends DomainQuery {

    private final String project;
    private final int number;
    private final String user;

    public FindIterationQuery(String project, int number, String user) {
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
