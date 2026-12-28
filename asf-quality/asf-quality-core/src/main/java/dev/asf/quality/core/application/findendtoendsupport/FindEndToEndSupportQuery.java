package dev.asf.quality.core.application.findendtoendsupport;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Whether a repository says how to run its end-to-end tests; answers with a {@code Boolean}. */
public class FindEndToEndSupportQuery extends DomainQuery {

    private final String repository;

    public FindEndToEndSupportQuery(String repository) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.repository = repository;
    }

    public String repository() {
        return repository;
    }
}
