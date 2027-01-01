package dev.asf.operations.rest;

import dev.asf.operations.core.CheckDetails;
import dev.asf.operations.core.application.findchecks.FindChecksQuery;
import java.security.Principal;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The checks of deployments to production. */
@RestController
public class DeploymentCheckController {

    private final QueryBus queries;

    public DeploymentCheckController(QueryBus queries) {
        this.queries = queries;
    }

    @GetMapping("/deployment-checks")
    public ChecksResponse all(@RequestParam(required = false) String repository, Principal user) {
        DomainQueryResponse<List<CheckDetails>> response =
                queries.push(new FindChecksQuery(user.getName(), repository));
        return new ChecksResponse(response.getResponse());
    }

    public record ChecksResponse(List<CheckDetails> checks) {}
}
