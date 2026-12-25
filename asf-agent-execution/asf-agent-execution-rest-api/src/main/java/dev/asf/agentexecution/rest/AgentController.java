package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.core.AgentRoleStatus;
import dev.asf.agentexecution.core.CanaryRecord;
import dev.asf.agentexecution.core.CanaryRejection;
import dev.asf.agentexecution.core.ReleaseRecord;
import dev.asf.agentexecution.core.application.findagentcanaries.FindAgentCanariesQuery;
import dev.asf.agentexecution.core.application.findagentreleases.FindAgentReleasesQuery;
import dev.asf.agentexecution.core.application.findagents.FindAgentsQuery;
import dev.asf.agentexecution.core.application.releaseagentversion.ReleaseAgentVersionCommand;
import dev.asf.agentexecution.core.application.startcanary.StartCanaryCommand;
import dev.asf.agentexecution.core.application.withdrawcanary.WithdrawCanaryCommand;
import java.math.BigDecimal;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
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

    @GetMapping("/agents/{role}/canaries")
    public List<CanaryRecord> canaries(@PathVariable String role) {
        DomainQueryResponse<List<CanaryRecord>> response = queries.push(new FindAgentCanariesQuery(role));
        return response.getResponse();
    }

    @PostMapping("/agents/{role}/canaries")
    public ResponseEntity<?> startCanary(
            @PathVariable String role, @RequestBody CanaryRequest request, Principal caller) {
        if (request.version() == null || request.version().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "version is required");
        }
        var response = commands.push(new StartCanaryCommand(
                role, request.version(), request.repositories(), request.limitUsd(), caller.getName(),
                request.reason()));
        if (!response.isSuccess()) {
            return rejected((CanaryRejection) response.getResponse());
        }
        var id = (UUID) response.getResponse();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(canaries(role).stream()
                        .filter(canary -> canary.id().equals(id))
                        .findFirst()
                        .orElseThrow());
    }

    @PostMapping("/agents/{role}/canaries/{id}/withdraw")
    public ResponseEntity<?> withdrawCanary(
            @PathVariable String role,
            @PathVariable UUID id,
            @RequestBody WithdrawalRequest request,
            Principal caller) {
        var response = commands.push(new WithdrawCanaryCommand(role, id, caller.getName(), request.reason()));
        return response.isSuccess()
                ? ResponseEntity.noContent().build()
                : rejected((CanaryRejection) response.getResponse());
    }

    private static ResponseEntity<?> rejected(CanaryRejection rejection) {
        var problem = switch (rejection) {
            case CanaryRejection.Invalid(var reason) -> ProblemDetail.forStatusAndDetail(
                    HttpStatus.BAD_REQUEST, reason);
            case CanaryRejection.Refused(var reason) -> ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, reason);
            case CanaryRejection.NotFound() -> ProblemDetail.forStatus(HttpStatus.NOT_FOUND);
            case CanaryRejection.Unavailable() -> ProblemDetail.forStatusAndDetail(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "The configured repositories cannot be read at the moment. Try again later.");
        };
        return ResponseEntity.of(problem).build();
    }

    /**
     * {@code limitUsd}, the average cost of a work item, has no default: whoever starts a canary decides what it may
     * cost. {@code reason} is needed for a version that was never released, if its role has no suite.
     */
    public record CanaryRequest(String version, List<String> repositories, BigDecimal limitUsd, String reason) {}

    public record WithdrawalRequest(String reason) {}

    /** {@code reason} is needed for a version that was never released. */
    public record ReleaseRequest(String version, String reason) {}
}
