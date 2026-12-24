package dev.asf.projectworkflow.core.application.findpeople;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with every {@code Person}, by name, for those who set up projects. */
public class FindPeopleQuery extends DomainQuery {

    public FindPeopleQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
