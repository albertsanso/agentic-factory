package dev.asf.operations.rest;

import dev.asf.operations.core.IncidentRejection;
import dev.asf.operations.core.application.closeincident.CloseIncidentCommand;
import dev.asf.operations.core.application.starthotfix.StartHotfixCommand;
import dev.asf.platform.kernel.WorkItemId;
import java.net.URI;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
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
    private final CommandBus commands;

    public IncidentController(QueryBus queries, CommandBus commands) {
        this.queries = queries;
        this.commands = commands;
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

    @PostMapping("/incidents/{id}/close")
    public ResponseEntity<Void> close(@PathVariable UUID id, Principal user) {
        accepted(commands.push(new CloseIncidentCommand(id, user.getName())));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/incidents/{id}/hotfix")
    public ResponseEntity<HotfixResponse> hotfix(@PathVariable UUID id, Principal user) {
        var workItem = (WorkItemId) accepted(commands.push(new StartHotfixCommand(id, user.getName())));
        return ResponseEntity.accepted()
                .location(URI.create("/work-items/" + workItem.value()))
                .body(new HotfixResponse(workItem.value()));
    }

    private static Object accepted(DomainCommandResponse response) {
        if (response.isSuccess()) {
            return response.getResponse();
        }
        var refused = (IncidentRejection) response.getResponse();
        var status = switch (refused.kind()) {
            case UNKNOWN -> HttpStatus.NOT_FOUND;
            case NOT_ALLOWED -> HttpStatus.FORBIDDEN;
            case REFUSED -> HttpStatus.CONFLICT;
        };
        throw new ResponseStatusException(status, refused.message());
    }

    public record HotfixResponse(UUID workItemId) {}

    public record IncidentsResponse(List<IncidentDetails> incidents) {}
}
