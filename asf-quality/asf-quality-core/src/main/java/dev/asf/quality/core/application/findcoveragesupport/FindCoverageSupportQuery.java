package dev.asf.quality.core.application.findcoveragesupport;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Whether a repository says how to measure its coverage; answers with a {@code Boolean}. */
public class FindCoverageSupportQuery extends DomainQuery {

    private final String repository;

    public FindCoverageSupportQuery(String repository) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.repository = repository;
    }

    public String repository() {
        return repository;
    }
}
