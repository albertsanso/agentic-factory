package dev.asf.execution.core.application.findrepositories;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the names of the configured repositories, sorted. */
public class FindRepositoriesQuery extends DomainQuery {

    public FindRepositoriesQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
