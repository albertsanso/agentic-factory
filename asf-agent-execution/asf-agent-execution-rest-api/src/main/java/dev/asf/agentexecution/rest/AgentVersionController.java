package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.core.AgentDefinitionCheck.Problem;
import dev.asf.agentexecution.core.VersionChanges;
import dev.asf.agentexecution.core.VersionDetails;
import dev.asf.agentexecution.core.VersionPreview;
import dev.asf.agentexecution.core.VersionRejection;
import dev.asf.agentexecution.core.application.approveagentversion.ApproveAgentVersionCommand;
import dev.asf.agentexecution.core.application.checkagentversion.CheckAgentVersionQuery;
import dev.asf.agentexecution.core.application.declineagentversion.DeclineAgentVersionCommand;
import dev.asf.agentexecution.core.application.findagentversion.FindAgentVersionQuery;
import dev.asf.agentexecution.core.application.publishagentversion.PublishAgentVersionCommand;
import java.security.Principal;
import java.util.List;
import java.util.stream.Collectors;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommandResponse;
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

/** Versions that people publish without a folder, and the approval of those with more tools. */
@RestController
public class AgentVersionController {

    private final CommandBus commands;
    private final QueryBus queries;

    public AgentVersionController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    /** The version with its prompt, which is content: for operators and auditors only. */
    @GetMapping("/agents/{role}/versions/{version}")
    public VersionDetails version(@PathVariable String role, @PathVariable String version) {
        DomainQueryResponse<VersionDetails> response = queries.push(new FindAgentVersionQuery(role, version));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return response.getResponse();
    }

    /** What {@link #publish} would do. Stores nothing. */
    @PostMapping("/agent-version-checks")
    public VersionPreview check(@RequestBody CheckRequest request) {
        if (isBlank(request.role()) || isBlank(request.base())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "role and base are required");
        }
        DomainQueryResponse<VersionPreview> response = queries.push(new CheckAgentVersionQuery(
                request.role(),
                request.base(),
                new VersionChanges(
                        request.prompt(), request.model(), request.effort(), request.tools(), request.calls(),
                        request.contextTokens())));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return response.getResponse();
    }

    /** The one who publishes is the authenticated caller, whatever the request says. */
    @PostMapping("/agents/{role}/versions")
    public ResponseEntity<?> publish(
            @PathVariable String role, @RequestBody VersionRequest request, Principal caller) {
        if (isBlank(request.base())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "base is required");
        }
        var response = commands.push(new PublishAgentVersionCommand(
                role,
                request.base(),
                new VersionChanges(
                        request.prompt(), request.model(), request.effort(), request.tools(), request.calls(),
                        request.contextTokens()),
                caller.getName(),
                request.reason()));
        return response.isSuccess()
                ? ResponseEntity.status(HttpStatus.CREATED)
                        .body(version(role, String.valueOf(response.getResponse())))
                : rejected(response);
    }

    @PostMapping("/agents/{role}/versions/{version}/approve")
    public ResponseEntity<?> approve(@PathVariable String role, @PathVariable String version, Principal caller) {
        return done(commands.push(new ApproveAgentVersionCommand(role, version, caller.getName())));
    }

    @PostMapping("/agents/{role}/versions/{version}/decline")
    public ResponseEntity<?> decline(
            @PathVariable String role,
            @PathVariable String version,
            @RequestBody DeclineRequest request,
            Principal caller) {
        return done(commands.push(
                new DeclineAgentVersionCommand(role, version, caller.getName(), request.reason())));
    }

    private static ResponseEntity<?> done(DomainCommandResponse response) {
        return response.isSuccess() ? ResponseEntity.noContent().build() : rejected(response);
    }

    private static ResponseEntity<?> rejected(DomainCommandResponse response) {
        var problem = switch ((VersionRejection) response.getResponse()) {
            case VersionRejection.Invalid(var problems) -> ProblemDetail.forStatusAndDetail(
                    HttpStatus.BAD_REQUEST,
                    problems.stream().map(Problem::message).collect(Collectors.joining(". ")));
            case VersionRejection.Refused(var reason) -> ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, reason);
            case VersionRejection.NotFound() -> ProblemDetail.forStatus(HttpStatus.NOT_FOUND);
        };
        return ResponseEntity.of(problem).build();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** A setting that is null stays as it is in {@code base}. */
    public record CheckRequest(
            String role,
            String base,
            String prompt,
            String model,
            String effort,
            List<String> tools,
            Integer calls,
            Integer contextTokens) {}

    /** As {@link CheckRequest}. {@code reason} is required. */
    public record VersionRequest(
            String base,
            String prompt,
            String model,
            String effort,
            List<String> tools,
            Integer calls,
            Integer contextTokens,
            String reason) {}

    public record DeclineRequest(String reason) {}
}
