package dev.asf.changedelivery.core.application.findreviewability;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code ReviewCheck} of a pull request. */
public class FindReviewabilityQuery extends DomainQuery {

    private final String repository;
    private final int number;

    public FindReviewabilityQuery(String repository, int number) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.repository = repository;
        this.number = number;
    }

    public String repository() {
        return repository;
    }

    public int number() {
        return number;
    }
}
