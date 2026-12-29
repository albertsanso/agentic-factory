package dev.asf.changedelivery.rest;

import dev.asf.changedelivery.core.BuildDetails;
import dev.asf.changedelivery.core.application.findbuildfailures.FindBuildFailuresQuery;
import java.security.Principal;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The failed builds that the factory judged: which were flaky, and which broken. */
@RestController
public class BuildFailureController {

    private final QueryBus queries;

    public BuildFailureController(QueryBus queries) {
        this.queries = queries;
    }

    @GetMapping("/build-failures")
    public List<BuildDetails> list(@RequestParam String repository, Principal user) {
        DomainQueryResponse<List<BuildDetails>> response =
                queries.push(new FindBuildFailuresQuery(repository, user.getName()));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No builds of this repository are known to you");
        }
        return response.getResponse();
    }
}
