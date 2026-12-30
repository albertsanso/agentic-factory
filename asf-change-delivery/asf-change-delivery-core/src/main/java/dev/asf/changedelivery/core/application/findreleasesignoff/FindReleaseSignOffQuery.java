package dev.asf.changedelivery.core.application.findreleasesignoff;

import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a {@code ReleaseWaiting}: whether a release waits, and who of {@code users} can decide it. */
public class FindReleaseSignOffQuery extends DomainQuery {

    private final String project;
    private final int number;
    private final List<String> users;

    public FindReleaseSignOffQuery(String project, int number, Collection<String> users) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.users = List.copyOf(users);
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public List<String> users() {
        return users;
    }
}
