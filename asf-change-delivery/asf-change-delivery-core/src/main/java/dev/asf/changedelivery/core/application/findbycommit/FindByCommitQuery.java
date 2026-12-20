package dev.asf.changedelivery.core.application.findbycommit;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code WorkItemId} that a commit belongs to, or fails if none does. */
public class FindByCommitQuery extends DomainQuery {

    private final String commit;

    public FindByCommitQuery(String commit) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.commit = commit;
    }

    public String commit() {
        return commit;
    }
}
