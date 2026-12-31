package dev.asf.quality.core.application.searchrepository;

import dev.asf.quality.core.domain.model.SearchCriterion;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Searches one repository, which takes minutes; answers with a {@code SearchOutcome}. */
public class SearchRepositoryQuery extends DomainQuery {

    private final UUID searchId;
    private final int attempt;
    private final String repository;
    private final SearchCriterion criterion;

    public SearchRepositoryQuery(UUID searchId, int attempt, String repository, SearchCriterion criterion) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.searchId = searchId;
        this.attempt = attempt;
        this.repository = repository;
        this.criterion = criterion;
    }

    public UUID searchId() {
        return searchId;
    }

    public int attempt() {
        return attempt;
    }

    public String repository() {
        return repository;
    }

    public SearchCriterion criterion() {
        return criterion;
    }
}
