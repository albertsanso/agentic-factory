package dev.asf.changedelivery.core.application.findrelease;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with one release of a project. */
public class FindReleaseQuery extends DomainQuery {

    private final String project;
    private final int number;

    public FindReleaseQuery(String project, int number) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }
}
