package dev.asf.execution.rest;

import dev.asf.execution.core.application.findrepositories.FindRepositoriesQuery;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RepositoryController {

    private final QueryBus queries;

    public RepositoryController(QueryBus queries) {
        this.queries = queries;
    }

    @GetMapping("/repositories")
    public List<String> repositories() {
        DomainQueryResponse<List<String>> response = queries.push(new FindRepositoriesQuery());
        return response.getResponse();
    }
}
