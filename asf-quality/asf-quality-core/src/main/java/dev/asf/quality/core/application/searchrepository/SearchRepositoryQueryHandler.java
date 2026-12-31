package dev.asf.quality.core.application.searchrepository;

import dev.asf.quality.core.RepositoryFind;
import dev.asf.quality.core.SearchOutcome;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class SearchRepositoryQueryHandler extends DomainQueryHandler<SearchRepositoryQuery, SearchOutcome> {

    private final RepositoryFind find;

    public SearchRepositoryQueryHandler(RepositoryFind find) {
        this.find = find;
    }

    @Override
    public DomainQueryResponse<SearchOutcome> handle(SearchRepositoryQuery query) {
        return DomainQueryResponse.sucessResponse(
                find.find(query.searchId(), query.attempt(), query.repository(), query.criterion()));
    }
}
