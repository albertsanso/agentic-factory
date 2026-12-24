package dev.asf.projectworkflow.core.application.findprojectofrepository;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code ProjectOutline} of the project that a repository belongs to, which is the default one if no other names it. */
public class FindProjectOfRepositoryQuery extends DomainQuery {

    private final String repository;

    public FindProjectOfRepositoryQuery(String repository) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.repository = repository;
    }

    public String repository() {
        return repository;
    }
}
