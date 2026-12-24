package dev.asf.workmanagement.core.application.findoverview;

import java.time.ZonedDateTime;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code Overview} of the projects that {@code user} may see; without any named, of all these. */
public class FindOverviewQuery extends DomainQuery {

    private final String user;
    private final Set<String> projects;

    public FindOverviewQuery(String user, Set<String> projects) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.user = user;
        this.projects = Set.copyOf(projects);
    }

    public String user() {
        return user;
    }

    public Set<String> projects() {
        return projects;
    }
}
