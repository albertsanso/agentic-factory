package dev.asf.workmanagement.rest;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.ImpactAnalysis.Impact;
import dev.asf.workmanagement.core.IterationDetails;
import dev.asf.workmanagement.core.application.decidescopechange.DecideScopeChangeCommand;
import dev.asf.workmanagement.core.application.findscopeimpact.FindScopeImpactQuery;
import dev.asf.workmanagement.core.application.submitscopechange.SubmitScopeChangeCommand;
import dev.asf.workmanagement.core.IterationReport;
import dev.asf.workmanagement.core.IterationReport.Decision;
import dev.asf.workmanagement.core.IterationSummary;
import dev.asf.workmanagement.core.application.closeiteration.CloseIterationCommand;
import dev.asf.workmanagement.core.IterationsView;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.Scope;
import dev.asf.platform.kernel.Signatures;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import dev.asf.workmanagement.core.ScopeApproval;
import dev.asf.workmanagement.core.application.changeiteration.ChangeIterationCommand;
import dev.asf.workmanagement.core.application.decidescope.DecideScopeCommand;
import dev.asf.workmanagement.core.application.enditeration.EndIterationCommand;
import dev.asf.workmanagement.core.application.finditeration.FindIterationQuery;
import dev.asf.workmanagement.core.application.finditerations.FindIterationsQuery;
import dev.asf.workmanagement.core.application.findscopeapprovals.FindScopeApprovalsQuery;
import dev.asf.workmanagement.core.application.planiteration.PlanIterationCommand;
import dev.asf.workmanagement.core.application.startiteration.StartIterationCommand;
import dev.asf.workmanagement.core.application.submitscope.SubmitScopeCommand;
import dev.asf.workmanagement.core.application.requestproposal.RequestProposalCommand;
import dev.asf.workmanagement.core.domain.model.Capacity;
import dev.asf.workmanagement.core.domain.model.Judgment;
import dev.asf.workmanagement.core.domain.model.ScopeDecision;
import dev.asf.workmanagement.rest.RequirementController.PieceResponse;
import dev.asf.workmanagement.rest.RequirementController.SliceBody;
import dev.asf.workmanagement.rest.RequirementController.SummaryResponse;
import dev.asf.workmanagement.rest.RequirementController.WorkResponse;
import java.math.BigDecimal;
import java.net.URI;
import java.security.Principal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Planning, approving and running iterations. {@code ProjectSeparation} keeps outsiders from all but the last list. */
@RestController
public class IterationController {

    private final CommandBus commands;
    private final QueryBus queries;

    private final Signatures signatures;

    public IterationController(CommandBus commands, QueryBus queries, Signatures signatures) {
        this.commands = commands;
        this.queries = queries;
        this.signatures = signatures;
    }

    @GetMapping("/projects/{key}/iterations")
    public ResponseEntity<?> all(@PathVariable String key, Principal caller) {
        DomainQueryResponse<Object> response = queries.push(new FindIterationsQuery(key, caller.getName()));
        return response.isSuccess()
                ? ResponseEntity.ok(IterationsResponse.of((IterationsView) response.getResponse()))
                : PlanningAnswers.refused(response.getResponse());
    }

    @GetMapping("/projects/{key}/iterations/{number}")
    public ResponseEntity<?> get(@PathVariable String key, @PathVariable int number, Principal caller) {
        DomainQueryResponse<Object> response = queries.push(new FindIterationQuery(key, number, caller.getName()));
        return response.isSuccess()
                ? ResponseEntity.ok(IterationResponse.of((IterationDetails) response.getResponse()))
                : PlanningAnswers.refused(response.getResponse());
    }

    /** Begins the next plan, with the length and capacity that the project sets. */
    @PostMapping("/projects/{key}/iterations")
    public ResponseEntity<?> plan(@PathVariable String key, @RequestBody GoalRequest request, Principal caller) {
        var response = commands.push(new PlanIterationCommand(key, request.goal(), caller.getName()));
        if (!response.isSuccess()) {
            return PlanningAnswers.refused(response.getResponse());
        }
        var number = (Integer) response.getResponse();
        return ResponseEntity.created(URI.create("/projects/%s/iterations/%d".formatted(key, number)))
                .body(get(key, number, caller).getBody());
    }

    /** Replaces the whole plan that was read with {@code revision}. */
    @PutMapping("/projects/{key}/iterations/{number}")
    public ResponseEntity<?> change(
            @PathVariable String key, @PathVariable int number, @RequestBody PlanRequest request, Principal caller) {
        return PlanningAnswers.checked(() -> {
            if (request.revision() == null) {
                throw PlanningAnswers.required("revision");
            }
            if (request.weeks() == null) {
                throw PlanningAnswers.required("weeks");
            }
            if (request.capacity() == null) {
                throw PlanningAnswers.required("capacity");
            }
            return changed(
                    key,
                    number,
                    caller,
                    new ChangeIterationCommand(
                            key,
                            number,
                            request.revision(),
                            request.goal(),
                            request.weeks(),
                            request.capacity().capacity(),
                            request.chosen(),
                            caller.getName()));
        });
    }

    @PostMapping("/projects/{key}/iterations/{number}/submit")
    public ResponseEntity<?> submit(
            @PathVariable String key, @PathVariable int number, @RequestBody RevisionRequest request, Principal caller) {
        return PlanningAnswers.checked(() -> {
            if (request.revision() == null) {
                throw PlanningAnswers.required("revision");
            }
            return changed(
                    key, number, caller, new SubmitScopeCommand(key, number, request.revision(), caller.getName()));
        });
    }

    /** {@code digest} names the scope that the caller saw: another one is refused. */
    @PostMapping("/projects/{key}/iterations/{number}/approve")
    public ResponseEntity<?> approve(
            @PathVariable String key, @PathVariable int number, @RequestBody DecisionBody request, Principal caller) {
        return decide(key, number, request, true, caller);
    }

    /** Needs a comment that says what should change. */
    @PostMapping("/projects/{key}/iterations/{number}/refuse")
    public ResponseEntity<?> refuse(
            @PathVariable String key, @PathVariable int number, @RequestBody DecisionBody request, Principal caller) {
        return decide(key, number, request, false, caller);
    }

    private ResponseEntity<?> decide(String key, int number, DecisionBody request, boolean approved, Principal caller) {
        return PlanningAnswers.checked(() -> {
            request.check();
            var signed = signed(request, caller, Signatures.scope(key, number));
            return changed(
                    key,
                    number,
                    caller,
                    new DecideScopeCommand(
                            key,
                            number,
                            request.digest(),
                            request.role(),
                            approved,
                            request.comment(),
                            caller.getName(),
                            signed));
        });
    }

    /** Takes the confirmation that the decision names, if it names one, which counts once. */
    private boolean signed(DecisionBody request, Principal caller, String subject) {
        if (request.signature() == null) {
            return false;
        }
        if (!signatures.redeem(request.signature(), caller.getName(), subject, request.digest())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "The signature does not count: it was used, is too old or was made for another decision");
        }
        return true;
    }

    @PostMapping("/projects/{key}/iterations/{number}/start")
    public ResponseEntity<?> start(@PathVariable String key, @PathVariable int number, Principal caller) {
        return changed(key, number, caller, new StartIterationCommand(key, number, caller.getName()));
    }

    /** Before its time is over. Work that runs goes on. */
    @PostMapping("/projects/{key}/iterations/{number}/end")
    public ResponseEntity<?> end(@PathVariable String key, @PathVariable int number, Principal caller) {
        return changed(key, number, caller, new EndIterationCommand(key, number, caller.getName()));
    }

    /** Asks an agent. The plan stays usable meanwhile, and what people chose stays in it. */
    @PostMapping("/projects/{key}/iterations/{number}/proposals")
    public ResponseEntity<?> propose(@PathVariable String key, @PathVariable int number, Principal caller) {
        return changed(key, number, caller, new RequestProposalCommand(key, number, caller.getName()));
    }

    /**
     * What a change of the scope would do, with the work as it is now. It changes nothing. {@code version} is null to
     * take the requirement out.
     */
    @PostMapping("/projects/{key}/iterations/{number}/impact")
    public ResponseEntity<?> impact(
            @PathVariable String key, @PathVariable int number, @RequestBody ScopeChangeRequest request) {
        return PlanningAnswers.checked(() -> {
            DomainQueryResponse<Object> response = queries.push(new FindScopeImpactQuery(
                    key, number, request.checkedRequirement(), request.version(), request.cancels()));
            return response.isSuccess()
                    ? ResponseEntity.ok(ImpactResponse.of((Impact) response.getResponse()))
                    : PlanningAnswers.refused(response.getResponse());
        });
    }

    /** {@code digest} names the effect that the caller saw: with another one, the change is refused. */
    @PostMapping("/projects/{key}/iterations/{number}/changes")
    public ResponseEntity<?> submitChange(
            @PathVariable String key,
            @PathVariable int number,
            @RequestBody ScopeChangeRequest request,
            Principal caller) {
        return PlanningAnswers.checked(() -> {
            if (request.digest() == null || request.digest().isBlank()) {
                throw PlanningAnswers.required("digest");
            }
            return changed(
                    key,
                    number,
                    caller,
                    new SubmitScopeChangeCommand(
                            key,
                            number,
                            request.checkedRequirement(),
                            request.version(),
                            request.cancels(),
                            request.digest(),
                            caller.getName()));
        });
    }

    @PostMapping("/projects/{key}/iterations/{number}/changes/{id}/approve")
    public ResponseEntity<?> approveChange(
            @PathVariable String key,
            @PathVariable int number,
            @PathVariable("id") int id,
            @RequestBody DecisionBody request,
            Principal caller) {
        return decideChange(key, number, id, request, true, caller);
    }

    /** Needs a comment. The version that was proposed waits in the backlog. */
    @PostMapping("/projects/{key}/iterations/{number}/changes/{id}/refuse")
    public ResponseEntity<?> refuseChange(
            @PathVariable String key,
            @PathVariable int number,
            @PathVariable("id") int id,
            @RequestBody DecisionBody request,
            Principal caller) {
        return decideChange(key, number, id, request, false, caller);
    }

    private ResponseEntity<?> decideChange(
            String key, int number, int id, DecisionBody request, boolean approved, Principal caller) {
        return PlanningAnswers.checked(() -> {
            request.check();
            var signed = signed(request, caller, Signatures.scopeChange(key, number, id));
            return changed(
                    key,
                    number,
                    caller,
                    new DecideScopeChangeCommand(
                            key,
                            number,
                            id,
                            request.digest(),
                            request.role(),
                            approved,
                            request.comment(),
                            caller.getName(),
                            signed));
        });
    }

    /** Needs a decision about each requirement that is unfinished: {@code carry-over} or {@code return}. */
    @PostMapping("/projects/{key}/iterations/{number}/close")
    public ResponseEntity<?> close(
            @PathVariable String key, @PathVariable int number, @RequestBody CloseRequest request, Principal caller) {
        return PlanningAnswers.checked(() -> changed(
                key, number, caller, new CloseIterationCommand(key, number, request.decided(), caller.getName())));
    }

    /** What waits for the caller, over all projects that they see. */
    @GetMapping("/scope-approvals")
    public List<ScopeApprovalResponse> approvals(Principal caller) {
        DomainQueryResponse<List<ScopeApproval>> response = queries.push(new FindScopeApprovalsQuery(caller.getName()));
        return response.getResponse().stream().map(ScopeApprovalResponse::of).toList();
    }

    private ResponseEntity<?> changed(String key, int number, Principal caller, DomainCommand command) {
        var response = commands.push(command);
        return response.isSuccess() ? get(key, number, caller) : PlanningAnswers.refused(response.getResponse());
    }

    /** 40 and not 4E+1. */
    static BigDecimal plain(BigDecimal amount) {
        return amount == null ? null : new BigDecimal(amount.toPlainString());
    }

    public record GoalRequest(String goal) {}

    public record RevisionRequest(Integer revision) {}

    /** {@code comment} is needed only to refuse. */
    public record DecisionBody(String role, String digest, String comment, String signature) {

        /** A decision without a signature. */
        public DecisionBody(String role, String digest, String comment) {
            this(role, digest, comment, null);
        }

        /** The confirmation counts as much as the password until it was used. */
        @Override
        public String toString() {
            return "DecisionBody[role=" + role + ", digest=" + digest + "]";
        }

        void check() {
            if (role == null || role.isBlank()) {
                throw PlanningAnswers.required("role");
            }
            if (digest == null || digest.isBlank()) {
                throw PlanningAnswers.required("digest");
            }
        }
    }

    /**
     * {@code version} is the one that the iteration is to commit, or null to take the requirement out. {@code work} says
     * for each affected work item that is not done whether it is cancelled or goes on.
     */
    public record ScopeChangeRequest(
            Integer requirement, Integer version, List<WorkDecisionBody> work, String digest) {

        int checkedRequirement() {
            if (requirement == null) {
                throw PlanningAnswers.required("requirement");
            }
            return requirement;
        }

        Map<WorkItemId, Boolean> cancels() {
            var cancels = new LinkedHashMap<WorkItemId, Boolean>();
            for (var one : work == null ? List.<WorkDecisionBody>of() : work) {
                if (one == null || one.workItem() == null || one.cancel() == null) {
                    throw PlanningRefusedException.invalid(
                            "work must say for each workItem whether to cancel it", "work");
                }
                cancels.put(new WorkItemId(one.workItem()), one.cancel());
            }
            return cancels;
        }
    }

    public record WorkDecisionBody(UUID workItem, Boolean cancel) {}

    /**
     * {@code criteria} are compared with the version that the iteration commits. {@code undecided} are the affected work
     * items that somebody must decide about before the change can be submitted, and {@code added} those that it adds.
     */
    public record ImpactResponse(
            int requirement,
            Integer from,
            Integer to,
            List<ChangedCriterionResponse> criteria,
            List<AffectedWorkResponse> work,
            List<UUID> undecided,
            List<SliceBody> added,
            UseResponse before,
            UseResponse after,
            List<ExcessResponse> excess,
            String digest) {

        static ImpactResponse of(Impact impact) {
            return impact == null
                    ? null
                    : new ImpactResponse(
                            impact.requirement(),
                            impact.from(),
                            impact.to(),
                            impact.criteria().stream()
                                    .map(one -> new ChangedCriterionResponse(
                                            one.id(), one.kind().name(), one.before(), one.now(), one.tests()))
                                    .toList(),
                            impact.work().stream()
                                    .map(one -> new AffectedWorkResponse(
                                            one.id().value(),
                                            one.title(),
                                            one.status().name(),
                                            one.live(),
                                            one.criteria(),
                                            one.tests(),
                                            one.cancel()))
                                    .toList(),
                            impact.undecided().stream().map(id -> id.value()).toList(),
                            impact.added().stream().map(SliceBody::of).toList(),
                            UseResponse.of(impact.before()),
                            UseResponse.of(impact.after()),
                            impact.excess().stream().map(ExcessResponse::of).toList(),
                            impact.digest());
        }
    }

    /** {@code kind} is NEW, CHANGED, REMOVED or UNCHANGED; {@code before} or {@code now} is null where there is none. */
    public record ChangedCriterionResponse(String id, String kind, String before, String now, List<String> tests) {}

    /** {@code cancel} is null if nobody has decided, or if it is done, which nothing changes. */
    public record AffectedWorkResponse(
            UUID id,
            String title,
            String status,
            boolean live,
            List<String> criteria,
            List<String> tests,
            Boolean cancel) {}

    /**
     * {@code status} is SUBMITTED, APPLIED, REFUSED or REPLACED. {@code impact} is its effect as it is now, or null once
     * it was decided. {@code problem} says why it cannot be approved any more, or is null. {@code digest} is what a
     * decision repeats.
     */
    public record ScopeChangeResponse(
            int id,
            SummaryResponse requirement,
            Integer from,
            Integer to,
            String status,
            String digest,
            String submittedBy,
            Instant submittedAt,
            List<String> missingRoles,
            List<ScopeDecisionResponse> decisions,
            ImpactResponse impact,
            String problem,
            List<String> decidable,
            String reason,
            boolean needsSignature) {

        static ScopeChangeResponse of(IterationDetails.Change change) {
            return new ScopeChangeResponse(
                    change.id(),
                    SummaryResponse.of(change.requirement()),
                    change.from(),
                    change.to(),
                    change.status().name(),
                    change.submission().digest(),
                    change.submission().submittedBy(),
                    change.submission().submittedAt(),
                    change.submission().missingRoles(),
                    change.submission().decisions().stream().map(ScopeDecisionResponse::of).toList(),
                    ImpactResponse.of(change.impact()),
                    change.problem(),
                    change.decidable(),
                    change.reason(),
                    change.submission().needsSignature());
        }
    }

    /**
     * The last proposal of an agent. {@code status} is RUNNING, APPLIED, FAILED or DISCARDED; {@code reason} says why it
     * is one of the last two. {@code served} is what the agent said about the requirements that serve the goal, and
     * {@code deferred} why each of the others was left out. {@code cost} is that of all proposals for the iteration.
     */
    public record ProposalResponse(
            String status,
            String requestedBy,
            Instant requestedAt,
            String reason,
            List<ServedResponse> served,
            List<DeferredResponse> deferred,
            CostResponse cost) {

        static ProposalResponse of(IterationDetails.LastProposal last) {
            if (last == null) {
                return null;
            }
            return new ProposalResponse(
                    last.status().name(),
                    last.requestedBy(),
                    last.requestedAt(),
                    last.reason(),
                    last.judgments().stream()
                            .filter(Judgment::servesGoal)
                            .map(one -> new ServedResponse(one.requirement(), one.reason()))
                            .toList(),
                    last.deferrals().stream()
                            .map(one -> new DeferredResponse(
                                    one.requirement(),
                                    last.titles().get(one.requirement()),
                                    one.reason().name(),
                                    one.dependency(),
                                    one.text()))
                            .toList(),
                    CostResponse.of(last.cost()));
        }
    }

    /** {@code reason} is what the agent wrote. */
    public record ServedResponse(int requirement, String reason) {}

    /**
     * {@code reason} is GOAL, for which {@code text} is what the agent wrote, or one that the factory computed:
     * DEPENDENCY, on the requirement {@code dependency}, REVIEW_TIME, AGENT_BUDGET, NOT_READY or NOT_JUDGED.
     */
    public record DeferredResponse(int requirement, String title, String reason, Integer dependency, String text) {}

    public record CloseRequest(List<DecidedBody> decisions) {

        Map<Integer, Decision> decided() {
            var decided = new LinkedHashMap<Integer, Decision>();
            for (var one : decisions == null ? List.<DecidedBody>of() : decisions) {
                if (one == null || one.requirement() == null) {
                    throw PlanningRefusedException.invalid(
                            "decisions must hold a requirement and a decision each", "decisions");
                }
                decided.put(one.requirement(), one.parsed());
            }
            return decided;
        }
    }

    /** {@code decision} is carry-over or return. */
    public record DecidedBody(Integer requirement, String decision) {

        private Decision parsed() {
            for (var candidate : Decision.values()) {
                if (name(candidate).equals(decision)) {
                    return candidate;
                }
            }
            throw PlanningRefusedException.invalid(
                    "A decision is carry-over or return", String.valueOf(requirement));
        }

        static String name(Decision decision) {
            return decision == null ? null : RequirementController.lower(decision).replace('_', '-');
        }
    }

    public record PlanRequest(
            Integer revision, String goal, Integer weeks, CapacityBody capacity, List<ChosenBody> commitments) {

        Map<Integer, Integer> chosen() {
            var chosen = new LinkedHashMap<Integer, Integer>();
            for (var one : commitments == null ? List.<ChosenBody>of() : commitments) {
                if (one == null || one.requirement() == null || one.version() == null) {
                    throw PlanningRefusedException.invalid(
                            "commitments must hold a requirement and a version each", "commitments");
                }
                if (chosen.put(one.requirement(), one.version()) != null) {
                    throw PlanningRefusedException.invalid(
                            "Requirement %d is committed twice".formatted(one.requirement()),
                            String.valueOf(one.requirement()));
                }
            }
            return chosen;
        }
    }

    public record ChosenBody(Integer requirement, Integer version) {}

    /** The two last amounts are what to expect of a work item. */
    public record CapacityBody(
            BigDecimal reviewHours,
            BigDecimal agentBudgetUsd,
            Integer reviewMinutesPerWorkItem,
            BigDecimal costPerWorkItemUsd) {

        Capacity capacity() {
            return new Capacity(
                    reviewHours,
                    agentBudgetUsd,
                    reviewMinutesPerWorkItem == null ? 0 : reviewMinutesPerWorkItem,
                    costPerWorkItemUsd);
        }

        static CapacityBody of(Capacity capacity) {
            return new CapacityBody(
                    plain(capacity.reviewHours()),
                    plain(capacity.agentBudgetUsd()),
                    capacity.reviewMinutesPerWorkItem(),
                    plain(capacity.costPerWorkItemUsd()));
        }
    }

    /**
     * Newest first. {@code reason} says why the project has none, or is null. {@code usualCostUsd} is the median of what
     * its last finished work items cost, or null.
     */
    public record IterationsResponse(
            List<IterationSummaryResponse> iterations, boolean plannable, String reason, BigDecimal usualCostUsd) {

        static IterationsResponse of(IterationsView view) {
            return new IterationsResponse(
                    view.iterations().stream().map(IterationSummaryResponse::of).toList(),
                    view.plannable(),
                    view.reason(),
                    plain(view.usualCostUsd()));
        }
    }

    public record IterationSummaryResponse(
            int number,
            String goal,
            String status,
            int requirements,
            Instant startedAt,
            Instant endsAt,
            Instant closedAt) {

        static IterationSummaryResponse of(IterationSummary summary) {
            return new IterationSummaryResponse(
                    summary.number(),
                    summary.goal(),
                    summary.status().name(),
                    summary.requirements(),
                    summary.startedAt(),
                    summary.endsAt(),
                    summary.closedAt());
        }
    }

    /**
     * {@code use} is estimated from the number of work items, and {@code excess} is what it takes too much of; empty if
     * the scope fits. {@code removed} are the requirements that people took out. A work item in one of
     * {@code repositoriesWithoutPullRequests} is done with its patch, so the next one starts without its change.
     * {@code obstacle} says why the iteration cannot start yet, or is null.
     */
    public record IterationResponse(
            int number,
            String goal,
            String status,
            int revision,
            int weeks,
            CapacityBody capacity,
            UseResponse use,
            List<ExcessResponse> excess,
            List<CommitmentResponse> commitments,
            List<RemovedResponse> removed,
            ApprovalResponse approval,
            String workflow,
            Instant startedAt,
            Instant endsAt,
            Instant endedAt,
            Instant closedAt,
            List<WorkResponse> work,
            List<String> repositoriesWithoutPullRequests,
            List<String> actions,
            String obstacle,
            ReportResponse report,
            List<ScopeChangeResponse> changes,
            ProposalResponse proposal) {

        static IterationResponse of(IterationDetails details) {
            var state = details.state();
            return new IterationResponse(
                    state.number(),
                    state.goal(),
                    state.status().name(),
                    state.revision(),
                    state.weeks(),
                    CapacityBody.of(details.capacity()),
                    UseResponse.of(details.use()),
                    details.excess().stream().map(ExcessResponse::of).toList(),
                    details.commitments().stream().map(CommitmentResponse::of).toList(),
                    details.removed().entrySet().stream()
                            .sorted(Map.Entry.comparingByKey())
                            .map(entry -> new RemovedResponse(entry.getKey(), entry.getValue()))
                            .toList(),
                    ApprovalResponse.of(details.approval()),
                    state.workflow() == null ? null : state.workflow().toString(),
                    state.startedAt(),
                    state.endsAt(),
                    state.endedAt(),
                    state.closedAt(),
                    details.work().stream().map(WorkResponse::of).toList(),
                    details.repositoriesWithoutPullRequests(),
                    details.actions().stream().sorted().map(Enum::name).toList(),
                    details.obstacle(),
                    ReportResponse.of(details.report()),
                    details.changes().stream().map(ScopeChangeResponse::of).toList(),
                    ProposalResponse.of(details.proposal()));
        }
    }

    public record UseResponse(int workItems, BigDecimal reviewHours, BigDecimal costUsd) {

        static UseResponse of(Scope.Use use) {
            return new UseResponse(use.workItems(), plain(use.reviewHours().stripTrailingZeros()), plain(use.costUsd()));
        }
    }

    /** {@code resource} is REVIEW_TIME, in hours, or AGENT_BUDGET, in dollars. */
    public record ExcessResponse(String resource, BigDecimal used, BigDecimal available) {

        static ExcessResponse of(Scope.Excess excess) {
            return new ExcessResponse(
                    excess.resource().name(),
                    plain(excess.used().stripTrailingZeros()),
                    plain(excess.available()));
        }
    }

    /**
     * What the iteration comes to, as it is now or, once it is closed, as it was then. {@code planning} is what the
     * proposals of an agent cost, which is no part of {@code actual}.
     */
    public record ReportResponse(
            List<DeliveredResponse> delivered,
            List<OpenResponse> open,
            int criteria,
            int covered,
            List<FindingResponse> findings,
            CostResponse estimated,
            CostResponse actual,
            CostResponse planning,
            ReviewResponse review,
            List<ReportedWorkResponse> work,
            List<UnplannedResponse> unplanned) {

        static ReportResponse of(IterationReport report) {
            return report == null
                    ? null
                    : new ReportResponse(
                            report.delivered().stream()
                                    .map(one -> new DeliveredResponse(one.requirement(), one.version(), one.title()))
                                    .toList(),
                            report.open().stream().map(OpenResponse::of).toList(),
                            report.criteria(),
                            report.covered(),
                            report.findings().stream()
                                    .map(one -> new FindingResponse(
                                            one.workItem().value(),
                                            one.source(),
                                            one.severity(),
                                            one.path(),
                                            one.problem()))
                                    .toList(),
                            CostResponse.of(report.estimated()),
                            CostResponse.of(report.actual()),
                            CostResponse.of(report.planning()),
                            new ReviewResponse(
                                    plain(report.review().estimatedHours()),
                                    report.review().decisions(),
                                    report.review().waitedMinutes()),
                            report.work().stream()
                                    .map(one -> new ReportedWorkResponse(
                                            one.id().value(),
                                            one.title(),
                                            one.requirement(),
                                            one.status().name(),
                                            one.carriedOver(),
                                            CostResponse.of(one.cost())))
                                    .toList(),
                            report.unplanned().stream()
                                    .map(one -> new UnplannedResponse(
                                            one.id().value(),
                                            one.title(),
                                            one.requester(),
                                            one.urgentReason(),
                                            one.status().name(),
                                            CostResponse.of(one.cost())))
                                    .toList());
        }
    }

    public record DeliveredResponse(int requirement, int version, String title) {}

    /**
     * {@code live} are the work items that returning the requirement cancels. {@code decision} is carry-over or return,
     * or null while nobody has decided.
     */
    public record OpenResponse(
            int requirement, int version, String title, List<String> criteria, List<LiveResponse> live, String decision) {

        static OpenResponse of(IterationReport.Open open) {
            return new OpenResponse(
                    open.requirement(),
                    open.version(),
                    open.title(),
                    open.criteria(),
                    open.live().stream()
                            .map(work -> new LiveResponse(
                                    work.id().value(), work.title(), work.status().name(), work.pullRequestUrl()))
                            .toList(),
                    DecidedBody.name(open.decision()));
        }
    }

    public record LiveResponse(UUID id, String title, String status, String pullRequestUrl) {}

    /** {@code source} is the role of the agent that reported it, or null for a check of the factory. */
    public record FindingResponse(UUID workItem, String source, String severity, String path, String problem) {}

    /** A lower bound unless it is {@code complete}. */
    public record CostResponse(BigDecimal usd, boolean complete) {

        static CostResponse of(IterationReport.Cost cost) {
            return new CostResponse(plain(cost.usd()), cost.complete());
        }
    }

    /** {@code waitedMinutes} is how long approvals waited, and not how long people read. */
    public record ReviewResponse(BigDecimal estimatedHours, int decisions, long waitedMinutes) {}

    public record ReportedWorkResponse(
            UUID id, String title, int requirement, String status, boolean carriedOver, CostResponse cost) {}

    public record UnplannedResponse(
            UUID id, String title, String requester, String urgentReason, String status, CostResponse cost) {}

    public record RemovedResponse(int requirement, String by) {}

    /**
     * {@code latest} is higher than {@code version} if another version waits in the backlog, and {@code chosenBy} is null
     * for what the factory chose. {@code left} of the work items are not done, and {@code open}
     * are the criteria that nothing covers yet.
     */
    public record CommitmentResponse(
            SummaryResponse requirement,
            int version,
            int latest,
            String chosenBy,
            boolean carriedOver,
            int left,
            List<String> open,
            List<PieceResponse> pieces,
            List<Integer> unfinishedDependencies,
            String obstacle) {

        static CommitmentResponse of(IterationDetails.Committed committed) {
            return new CommitmentResponse(
                    SummaryResponse.of(committed.requirement()),
                    committed.version(),
                    committed.latest(),
                    committed.chosenBy(),
                    committed.carriedOver(),
                    committed.left(),
                    committed.open(),
                    committed.pieces().stream().map(PieceResponse::of).toList(),
                    committed.unfinishedDependencies(),
                    committed.obstacle());
        }
    }

    /**
     * {@code digest} names the scope as it is, and a decision repeats it. {@code decidable} are the roles that the caller
     * can decide for, or {@code reason} says why there is none.
     */
    public record ApprovalResponse(
            List<String> requiredRoles,
            List<String> missingRoles,
            String digest,
            String submittedBy,
            Instant submittedAt,
            boolean outdated,
            List<ScopeDecisionResponse> decisions,
            List<String> decidable,
            String reason,
            boolean needsSignature) {

        static ApprovalResponse of(IterationDetails.Approval approval) {
            return new ApprovalResponse(
                    approval.requiredRoles(),
                    approval.missingRoles(),
                    approval.digest(),
                    approval.submittedBy(),
                    approval.submittedAt(),
                    approval.outdated(),
                    approval.decisions().stream().map(ScopeDecisionResponse::of).toList(),
                    approval.decidable(),
                    approval.reason(),
                    approval.needsSignature());
        }
    }

    public record ScopeDecisionResponse(
            String role, String person, boolean approved, String comment, Instant decidedAt, String meaning) {

        static ScopeDecisionResponse of(ScopeDecision decision) {
            return new ScopeDecisionResponse(
                    decision.role(), decision.person(), decision.approved(), decision.comment(), decision.decidedAt(),
                    decision.meaning());
        }
    }

    /** {@code change} is null for the scope of an iteration that has not started. */
    public record ScopeApprovalResponse(
            String project,
            int iteration,
            Integer change,
            String goal,
            List<String> roles,
            String submittedBy,
            Instant waitingSince) {

        static ScopeApprovalResponse of(ScopeApproval approval) {
            return new ScopeApprovalResponse(
                    approval.project(),
                    approval.iteration(),
                    approval.change(),
                    approval.goal(),
                    approval.roles(),
                    approval.submittedBy(),
                    approval.submittedAt());
        }
    }
}
