package dev.asf.changedelivery.core.application.findreleases;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the releases of a project, the newest first. */
public class FindReleasesQuery extends DomainQuery {

    private final String project;

    public FindReleasesQuery(String project) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
    }

    public String project() {
        return project;
    }
}
