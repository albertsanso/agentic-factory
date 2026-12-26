package dev.asf.agentexecution.core.application.findexternaltools;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code ExternalToolList} of the configured servers. */
public class FindExternalToolsQuery extends DomainQuery {

    public FindExternalToolsQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
