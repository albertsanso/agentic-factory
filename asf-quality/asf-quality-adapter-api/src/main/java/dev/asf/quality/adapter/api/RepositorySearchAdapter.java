package dev.asf.quality.adapter.api;

import dev.asf.quality.api.RepositorySearch;
import dev.asf.quality.api.SearchCriterion;
import dev.asf.quality.api.SearchResult;
import dev.asf.quality.core.SearchOutcome;
import dev.asf.quality.core.application.searchrepository.SearchRepositoryQuery;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link RepositorySearch} to other contexts in the same process. */
public class RepositorySearchAdapter implements RepositorySearch {

    private final QueryBus queries;

    public RepositorySearchAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public SearchResult search(UUID searchId, int attempt, String repository, SearchCriterion criterion) {
        DomainQueryResponse<SearchOutcome> response = queries.push(
                new SearchRepositoryQuery(searchId, attempt, repository, criterion(criterion)));
        var outcome = response.getResponse();
        return new SearchResult(
                SearchResult.Outcome.valueOf(outcome.status().name()),
                outcome.matches().stream()
                        .map(m -> new SearchResult.Match(m.path(), m.name(), m.version()))
                        .toList(),
                outcome.more(),
                outcome.reason(),
                outcome.vulnerabilityData(),
                outcome.retryable());
    }

    private static dev.asf.quality.core.domain.model.SearchCriterion criterion(SearchCriterion criterion) {
        return switch (criterion) {
            case SearchCriterion.Advisory a ->
                new dev.asf.quality.core.domain.model.SearchCriterion.Advisory(a.id());
            case SearchCriterion.Dependency d -> new dev.asf.quality.core.domain.model.SearchCriterion.Dependency(
                    d.ecosystem(), d.name(), d.version());
            case SearchCriterion.Text t ->
                new dev.asf.quality.core.domain.model.SearchCriterion.Text(t.text(), t.paths());
        };
    }
}
