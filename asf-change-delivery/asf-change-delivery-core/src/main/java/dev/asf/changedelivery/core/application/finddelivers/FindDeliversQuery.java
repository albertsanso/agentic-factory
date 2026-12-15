package dev.asf.changedelivery.core.application.finddelivers;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a Boolean: whether work on the repository ends with a pull request. */
public class FindDeliversQuery extends DomainQuery {

    private final String repository;

    public FindDeliversQuery(String repository) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.repository = repository;
    }

    public String repository() {
        return repository;
    }
}
