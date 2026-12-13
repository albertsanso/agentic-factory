package dev.asf.workmanagement.core.application.findrepositories;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the names that an intent can give as its repository, or fails if they cannot be asked for. */
public class FindRepositoriesQuery extends DomainQuery {

    public FindRepositoriesQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
