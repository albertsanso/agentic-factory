package dev.asf.quality.rest;

import dev.asf.quality.core.EvaluationRejection;
import dev.asf.quality.core.EvaluationReport;
import dev.asf.quality.core.application.findevaluation.FindEvaluationQuery;
import dev.asf.quality.core.application.findevaluations.FindEvaluationsQuery;
import dev.asf.quality.core.application.requestevaluation.RequestEvaluationCommand;
import dev.asf.quality.core.application.stopevaluation.StopEvaluationCommand;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Evaluations of agent versions. A person asks for each; nothing else starts one. */
@RestController
public class EvaluationController {

    private final CommandBus commands;
    private final QueryBus queries;

    public EvaluationController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    /** Answers with the evaluations that run for the request: that of the version, and of the released one. */
    @PostMapping("/evaluations")
    public ResponseEntity<?> request(@RequestBody EvaluationRequest request, Principal caller) {
        if (isBlank(request.role()) || isBlank(request.version())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "role and version are required");
        }
        var response = commands.push(new RequestEvaluationCommand(
                request.role(), request.version(), request.limitUsd(), caller.getName()));
        if (!response.isSuccess()) {
            return rejected((EvaluationRejection) response.getResponse());
        }
        @SuppressWarnings("unchecked")
        var ids = (List<UUID>) response.getResponse();
        return ResponseEntity.accepted().body(ids.stream().map(this::evaluation).toList());
    }

    @GetMapping("/evaluations")
    public List<EvaluationReport> evaluations(@RequestParam(required = false) String role) {
        DomainQueryResponse<List<EvaluationReport>> response = queries.push(new FindEvaluationsQuery(role));
        return response.getResponse();
    }

    @GetMapping("/evaluations/{id}")
    public EvaluationReport evaluation(@PathVariable UUID id) {
        DomainQueryResponse<EvaluationReport> response = queries.push(new FindEvaluationQuery(id));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return response.getResponse();
    }

    @PostMapping("/evaluations/{id}/stop")
    public ResponseEntity<?> stop(@PathVariable UUID id) {
        var response = commands.push(new StopEvaluationCommand(id));
        return response.isSuccess()
                ? ResponseEntity.noContent().build()
                : rejected((EvaluationRejection) response.getResponse());
    }

    private static ResponseEntity<?> rejected(EvaluationRejection rejection) {
        var problem = switch (rejection) {
            case EvaluationRejection.Invalid(var reason) -> ProblemDetail.forStatusAndDetail(
                    HttpStatus.BAD_REQUEST, reason);
            case EvaluationRejection.Refused(var reason) -> ProblemDetail.forStatusAndDetail(
                    HttpStatus.CONFLICT, reason);
            case EvaluationRejection.NotFound() -> ProblemDetail.forStatus(HttpStatus.NOT_FOUND);
            case EvaluationRejection.Unavailable() -> ProblemDetail.forStatusAndDetail(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "The configured repositories cannot be read at the moment. Try again later.");
        };
        return ResponseEntity.of(problem).build();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** {@code limitUsd} has no default: whoever starts an evaluation decides what it may cost. */
    public record EvaluationRequest(String role, String version, BigDecimal limitUsd) {}
}
