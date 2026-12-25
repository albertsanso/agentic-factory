package dev.asf.agentexecution.core.application.findversionsinuse;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code VersionInUse} of every role, by role, the released one first. */
public class FindVersionsInUseQuery extends DomainQuery {

    public FindVersionsInUseQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
