package dev.asf.governance.rest;

import dev.asf.governance.core.Decidability;
import dev.asf.governance.core.GateDetails;
import dev.asf.governance.core.GateRejection;
import dev.asf.governance.core.application.approvegate.ApproveGateCommand;
import dev.asf.governance.core.application.finddecidablegates.FindDecidableGatesQuery;
import dev.asf.governance.core.application.findgate.FindGateQuery;
import dev.asf.governance.core.application.findworkitemgates.FindWorkItemGatesQuery;
import dev.asf.governance.core.application.requestgatechanges.RequestGateChangesCommand;
import dev.asf.governance.core.domain.model.Decision;
import dev.asf.governance.core.domain.model.Evidence;
import dev.asf.governance.core.domain.model.RiskReason;
import dev.asf.platform.kernel.Signatures;
import dev.asf.platform.kernel.WorkItemId;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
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

/** Where people see what waits for them and decide about it. */
@RestController
public class GateController {

    private final CommandBus commands;
    private final QueryBus queries;

    private final Signatures signatures;

    public GateController(CommandBus commands, QueryBus queries, Signatures signatures) {
        this.commands = commands;
        this.queries = queries;
        this.signatures = signatures;
    }

    /** The open gates that the caller can decide now, oldest first. */
    @GetMapping("/gates")
    public List<OpenGate> open(Principal caller) {
        DomainQueryResponse<List<GateDetails>> response =
                queries.push(new FindDecidableGatesQuery(caller.getName()));
        return response.getResponse().stream().map(OpenGate::of).toList();
    }

    @GetMapping("/gates/{id}")
    public GateResponse get(@PathVariable UUID id, Principal caller) {
        DomainQueryResponse<GateDetails> response = queries.push(new FindGateQuery(id, caller.getName()));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, GateRejection.NOT_FOUND.message());
        }
        return GateResponse.of(response.getResponse());
    }

    /** All gates of the work item, newest first. */
    @GetMapping("/work-items/{id}/gates")
    public List<GateResponse> ofWorkItem(@PathVariable UUID id, Principal caller) {
        DomainQueryResponse<List<GateDetails>> response =
                queries.push(new FindWorkItemGatesQuery(new WorkItemId(id), caller.getName()));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return response.getResponse().stream().map(GateResponse::of).toList();
    }

    @PostMapping("/gates/{id}/approve")
    public ResponseEntity<?> approve(
            @PathVariable UUID id, @RequestBody DecisionRequest request, Principal caller) {
        require(request.role(), "role");
        require(request.change(), "change");
        var signed = request.signature() != null;
        if (signed
                && !signatures.redeem(
                        request.signature(), caller.getName(), Signatures.gate(id), request.change())) {
            return ResponseEntity.of(ProblemDetail.forStatusAndDetail(
                            HttpStatus.FORBIDDEN,
                            "The signature does not count: it was used, is too old or was made for another decision"))
                    .build();
        }
        return decide(
                id,
                caller,
                new ApproveGateCommand(id, caller.getName(), request.role(), request.change(), signed));
    }

    @PostMapping("/gates/{id}/request-changes")
    public ResponseEntity<?> requestChanges(
            @PathVariable UUID id, @RequestBody DecisionRequest request, Principal caller) {
        require(request.role(), "role");
        require(request.change(), "change");
        require(request.comment(), "comment");
        return decide(
                id,
                caller,
                new RequestGateChangesCommand(
                        id, caller.getName(), request.role(), request.change(), request.comment()));
    }

    private ResponseEntity<?> decide(UUID id, Principal caller, DomainCommand command) {
        var response = commands.push(command);
        if (response.isSuccess()) {
            return ResponseEntity.ok(get(id, caller));
        }
        var rejection = (GateRejection) response.getResponse();
        var status = switch (rejection) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case REQUESTER, ONLY_REQUESTER, NOT_AN_APPROVER, OWN_COMMIT, UNKNOWN_LOGIN, SIGNATURE_REQUIRED ->
                    HttpStatus.FORBIDDEN;
            case NO_COMMENT -> HttpStatus.BAD_REQUEST;
            case CLOSED, OTHER_CHANGE, ROLE_NOT_MISSING, ALREADY_APPROVED -> HttpStatus.CONFLICT;
        };
        return ResponseEntity.of(ProblemDetail.forStatusAndDetail(status, rejection.message()))
                .build();
    }

    private static void require(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, name + " is required");
        }
    }

    /** {@code change} is the digest of the change, or the SHA-256 of the specification, that the caller decides about. */
    public record DecisionRequest(String role, String change, String comment, String signature) {

        /** A decision without a signature. */
        public DecisionRequest(String role, String change, String comment) {
            this(role, change, comment, null);
        }

        /** The confirmation counts as much as the password until it was used. */
        @Override
        public String toString() {
            return "DecisionRequest[role=" + role + ", change=" + change + "]";
        }
    }

    public record OpenGate(
            UUID id,
            String workItemId,
            String repository,
            String project,
            String description,
            String stage,
            String subject,
            int tier,
            List<String> missingRoles,
            Instant waitingSince) {

        static OpenGate of(GateDetails gate) {
            return new OpenGate(
                    gate.id(),
                    gate.workItemId().toString(),
                    gate.repository(),
                    gate.project(),
                    gate.description(),
                    gate.stage(),
                    gate.subject().name(),
                    gate.tier().level(),
                    gate.missingRoles(),
                    gate.openedAt());
        }
    }

    /**
     * {@code subject} is {@code CHANGE} or {@code SPECIFICATION}, and {@code change} the digest of either.
     * {@code policyVersion} is that of the assessment that the gate rests on, or null if it is not known.
     * {@code authors} are those who authored or committed the commits that people pushed to the change, and who
     * therefore do not decide about it. {@code decidable} is about the caller.
     */
    public record GateResponse(
            UUID id,
            String workItemId,
            String project,
            String stage,
            String status,
            int tier,
            String policyVersion,
            List<String> requiredRoles,
            List<String> missingRoles,
            String subject,
            String change,
            Instant openedAt,
            List<Reason> reasons,
            List<Check> evidence,
            List<DecisionResponse> decisions,
            List<String> authors,
            Decidable decidable,
            boolean needsSignature) {

        static GateResponse of(GateDetails gate) {
            return new GateResponse(
                    gate.id(),
                    gate.workItemId().toString(),
                    gate.project(),
                    gate.stage(),
                    gate.status().name(),
                    gate.tier().level(),
                    gate.policyVersion() == null ? null : gate.policyVersion().toString(),
                    gate.requiredRoles(),
                    gate.missingRoles(),
                    gate.subject().name(),
                    gate.changeDigest(),
                    gate.openedAt(),
                    gate.evidence().reasons().stream().map(Reason::of).toList(),
                    gate.evidence().items().stream().map(Check::of).toList(),
                    gate.decisions().stream().map(DecisionResponse::of).toList(),
                    gate.authors(),
                    Decidable.of(gate.decidable()),
                    gate.needsSignature());
        }
    }

    /** The roles for which the caller can decide now, or the {@code reason} why for none. */
    public record Decidable(List<String> roles, String reason) {

        static Decidable of(Decidability decidable) {
            return new Decidable(
                    List.copyOf(decidable.roles()),
                    decidable.rejection() == null ? null : decidable.rejection().message());
        }
    }

    public record Reason(String rule, int tier, List<String> files, String detail) {

        static Reason of(RiskReason reason) {
            return new Reason(reason.rule(), reason.tier().level(), reason.files(), reason.detail());
        }
    }

    /** {@code detail} of a report is in the words of the agent with the role {@code agentRole}. */
    public record Check(String check, String mark, String subject, String agentRole, String detail) {

        static Check of(Evidence.Item item) {
            return new Check(
                    item.check().name(), item.mark().name(), item.subject(), item.agentRole(), item.detail());
        }
    }

    public record DecisionResponse(
            String role,
            String approver,
            String decision,
            String comment,
            String change,
            Instant decidedAt,
            String meaning) {

        static DecisionResponse of(Decision decision) {
            return new DecisionResponse(
                    decision.role(),
                    decision.approver(),
                    decision.approved() ? "APPROVED" : "CHANGES_REQUESTED",
                    decision.comment(),
                    decision.changeDigest(),
                    decision.decidedAt(),
                    decision.meaning());
        }
    }
}
