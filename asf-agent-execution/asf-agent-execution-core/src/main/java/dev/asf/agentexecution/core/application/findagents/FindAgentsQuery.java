package dev.asf.agentexecution.core.application.findagents;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Every role with its versions, ordered by role. */
public class FindAgentsQuery extends DomainQuery {

    public FindAgentsQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
