package dev.asf.quality.rest;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.core.AcceptRejection;
import dev.asf.quality.core.VerificationDetails;
import dev.asf.quality.core.application.acceptfinding.AcceptFindingCommand;
import dev.asf.quality.core.application.findverifications.FindVerificationsQuery;
import dev.asf.quality.core.domain.model.Criterion;
import dev.asf.quality.core.domain.model.Finding;
import java.security.Principal;
import java.time.Instant;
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

/** What the checks of a work item found, and the acceptance of findings that are false positives. */
@RestController
public class VerificationController {

    private final CommandBus commands;
    private final QueryBus queries;

    public VerificationController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    /** Oldest first. */
    @GetMapping("/work-items/{id}/verifications")
    public List<VerificationResponse> ofWorkItem(@PathVariable UUID id) {
        DomainQueryResponse<List<VerificationDetails>> response =
                queries.push(new FindVerificationsQuery(new WorkItemId(id)));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return response.getResponse().stream().map(VerificationResponse::of).toList();
    }

    @PostMapping("/work-items/{id}/accepted-findings")
    public ResponseEntity<?> accept(@PathVariable UUID id, @RequestBody AcceptRequest request, Principal caller) {
        if (request.fingerprint() == null || request.fingerprint().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "fingerprint is required");
        }
        var response = commands.push(new AcceptFindingCommand(
                new WorkItemId(id), request.fingerprint(), request.reason(), caller.getName()));
        if (response.isSuccess()) {
            return ResponseEntity.noContent().build();
        }
        var rejection = (AcceptRejection) response.getResponse();
        var status = switch (rejection) {
            case NOT_FOUND, UNKNOWN_FINDING -> HttpStatus.NOT_FOUND;
            case NOT_AN_APPROVER, REQUESTER -> HttpStatus.FORBIDDEN;
            case NO_REASON -> HttpStatus.BAD_REQUEST;
        };
        return ResponseEntity.of(ProblemDetail.forStatusAndDetail(status, rejection.message()))
                .build();
    }

    public record AcceptRequest(String fingerprint, String reason) {}

    public record VerificationResponse(
            UUID id,
            String stage,
            String status,
            Instant requestedAt,
            Instant finishedAt,
            String reason,
            List<CriterionResponse> criteria,
            List<FindingResponse> findings,
            String vulnerabilityData) {

        static VerificationResponse of(VerificationDetails verification) {
            return new VerificationResponse(
                    verification.id(),
                    verification.stage(),
                    verification.status().name(),
                    verification.requestedAt(),
                    verification.finishedAt(),
                    verification.reason(),
                    verification.criteria().stream().map(CriterionResponse::of).toList(),
                    verification.findings().stream().map(FindingResponse::of).toList(),
                    verification.vulnerabilityData());
        }
    }

    public record CriterionResponse(String name, String required, String measured, boolean met) {

        static CriterionResponse of(Criterion criterion) {
            return new CriterionResponse(
                    criterion.name(), criterion.required(), criterion.measured(), criterion.met());
        }
    }

    public record FindingResponse(
            String severity,
            String check,
            String rule,
            String path,
            int line,
            String problem,
            String consequence,
            String fingerprint,
            String acceptedBy,
            String acceptanceReason) {

        static FindingResponse of(Finding finding) {
            var accepted = finding.accepted();
            return new FindingResponse(
                    finding.severity().label(),
                    finding.category(),
                    finding.rule(),
                    finding.path(),
                    finding.line(),
                    finding.problem(),
                    finding.consequence(),
                    finding.fingerprint(),
                    accepted == null ? null : accepted.by(),
                    accepted == null ? null : accepted.reason());
        }
    }
}
