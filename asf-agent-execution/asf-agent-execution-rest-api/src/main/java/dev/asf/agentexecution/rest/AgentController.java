package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.core.AgentRoleStatus;
import dev.asf.agentexecution.core.ReleaseRecord;
import dev.asf.agentexecution.core.application.findagentreleases.FindAgentReleasesQuery;
import dev.asf.agentexecution.core.application.findagents.FindAgentsQuery;
import dev.asf.agentexecution.core.application.releaseagentversion.ReleaseAgentVersionCommand;
import java.security.Principal;
import java.util.List;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The roles of the agents, their versions, and which version new work gets. */
@RestController
public class AgentController {

    private final CommandBus commands;
    private final QueryBus queries;

    public AgentController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @GetMapping("/agents")
    public List<AgentRoleStatus> agents() {
        DomainQueryResponse<List<AgentRoleStatus>> response = queries.push(new FindAgentsQuery());
        return response.getResponse();
    }

    @GetMapping("/agents/{role}/releases")
    public List<ReleaseRecord> releases(@PathVariable String role) {
        DomainQueryResponse<List<ReleaseRecord>> response = queries.push(new FindAgentReleasesQuery(role));
        if (response.getResponse().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return response.getResponse();
    }

    /** The one who releases is the authenticated caller, whatever the request says. */
    @PostMapping("/agents/{role}/releases")
    public ResponseEntity<?> release(
            @PathVariable String role, @RequestBody ReleaseRequest request, Principal caller) {
        if (request.version() == null || request.version().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "version is required");
        }
        var response = commands.push(new ReleaseAgentVersionCommand(
                role, request.version(), caller.getName(), request.reason()));
        if (!response.isSuccess()) {
            return ResponseEntity.of(ProblemDetail.forStatusAndDetail(
                            HttpStatus.CONFLICT, String.valueOf(response.getResponse())))
                    .build();
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(releases(role).getFirst());
    }

    /** {@code reason} is needed for a version that was never released. */
    public record ReleaseRequest(String version, String reason) {}
}
