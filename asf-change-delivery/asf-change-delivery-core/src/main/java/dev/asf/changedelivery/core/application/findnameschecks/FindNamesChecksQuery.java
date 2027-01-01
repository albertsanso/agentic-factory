package dev.asf.changedelivery.core.application.findnameschecks;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers whether the settings of a repository name the checks of a pull request that count. */
public class FindNamesChecksQuery extends DomainQuery {

    private final String repository;

    public FindNamesChecksQuery(String repository) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.repository = repository;
    }

    public String repository() {
        return repository;
    }
}
