package dev.asf.changedelivery.core.application.findreleaseapprovals;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a list of {@code ReleaseApproval}: what this user can decide. */
public class FindReleaseApprovalsQuery extends DomainQuery {

    private final String user;

    public FindReleaseApprovalsQuery(String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.user = user;
    }

    public String user() {
        return user;
    }
}
