package dev.asf.governance.core.application.findprovenancebycommit;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code Provenance} of the work item that a commit belongs to, or fails if none does. */
public class FindProvenanceByCommitQuery extends DomainQuery {

    private final String commit;

    public FindProvenanceByCommitQuery(String commit) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.commit = commit;
    }

    public String commit() {
        return commit;
    }
}
