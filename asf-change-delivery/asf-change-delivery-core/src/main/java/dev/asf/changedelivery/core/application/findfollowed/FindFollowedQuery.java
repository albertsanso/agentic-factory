package dev.asf.changedelivery.core.application.findfollowed;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the work items whose pull request is followed. */
public class FindFollowedQuery extends DomainQuery {

    public FindFollowedQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
