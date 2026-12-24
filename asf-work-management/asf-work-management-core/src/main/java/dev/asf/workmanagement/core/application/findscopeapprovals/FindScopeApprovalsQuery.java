package dev.asf.workmanagement.core.application.findscopeapprovals;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a list of {@code ScopeApproval}: what this user can decide now, over all projects. */
public class FindScopeApprovalsQuery extends DomainQuery {

    private final String user;

    public FindScopeApprovalsQuery(String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.user = user;
    }

    public String user() {
        return user;
    }
}
