package dev.asf.operations.core.application.findpendingchecks;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the IDs of the checks that are not decided. */
public class FindPendingChecksQuery extends DomainQuery {

    public FindPendingChecksQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
