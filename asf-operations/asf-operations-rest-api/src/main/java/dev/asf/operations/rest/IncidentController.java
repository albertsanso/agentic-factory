package dev.asf.operations.rest;

import dev.asf.operations.core.IncidentDetails;
import dev.asf.operations.core.application.findincident.FindIncidentQuery;
import dev.asf.operations.core.application.findincidents.FindIncidentsQuery;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class IncidentController {

    private final QueryBus queries;

    public IncidentController(QueryBus queries) {
        this.queries = queries;
    }

    @GetMapping("/incidents")
    public IncidentsResponse all(@RequestParam(required = false) String repository, Principal user) {
        DomainQueryResponse<List<IncidentDetails>> response =
                queries.push(new FindIncidentsQuery(user.getName(), repository));
        return new IncidentsResponse(response.getResponse());
    }

    @GetMapping("/incidents/{id}")
    public IncidentDetails one(@PathVariable UUID id, Principal user) {
        DomainQueryResponse<IncidentDetails> response = queries.push(new FindIncidentQuery(user.getName(), id));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no incident " + id);
        }
        return response.getResponse();
    }

    public record IncidentsResponse(List<IncidentDetails> incidents) {}
}
