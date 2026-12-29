package dev.asf.changedelivery.core.application.findbuildfailures;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with the judged failures of a repository, newest first, at most 100. It fails for a repository that has no
 * pull requests and for one in a project that {@code user} has no access to, in the same way.
 */
public class FindBuildFailuresQuery extends DomainQuery {

    private final String repository;
    private final String user;

    public FindBuildFailuresQuery(String repository, String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.repository = repository;
        this.user = user;
    }

    public String repository() {
        return repository;
    }

    public String user() {
        return user;
    }
}
