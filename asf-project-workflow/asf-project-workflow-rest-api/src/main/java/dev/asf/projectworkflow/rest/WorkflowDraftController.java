package dev.asf.projectworkflow.rest;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.DraftCheck;
import dev.asf.projectworkflow.core.DraftCheckResult;
import dev.asf.projectworkflow.core.RecentComparison;
import dev.asf.projectworkflow.core.WorkflowDraftDetails;
import dev.asf.projectworkflow.core.WorkflowRefusal;
import dev.asf.projectworkflow.core.application.checkworkflowdraft.CheckWorkflowDraftQuery;
import dev.asf.projectworkflow.core.application.deleteworkflowdraft.DeleteWorkflowDraftCommand;
import dev.asf.projectworkflow.core.application.findworkflowdraft.FindWorkflowDraftQuery;
import dev.asf.projectworkflow.core.application.findworkflowdrafts.FindWorkflowDraftsQuery;
import dev.asf.projectworkflow.core.application.saveworkflowdraft.SaveWorkflowDraftCommand;
import dev.asf.projectworkflow.core.domain.model.DraftContent;
import dev.asf.projectworkflow.core.domain.model.Exit;
import dev.asf.projectworkflow.core.domain.model.Gate;
import dev.asf.projectworkflow.core.domain.model.IterationRules;
import dev.asf.projectworkflow.core.domain.model.ReleaseRules;
import dev.asf.projectworkflow.core.domain.model.Rework;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.Tasks;
import dev.asf.projectworkflow.core.domain.model.WorkflowDraft;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Where operators edit workflows as drafts that no work uses, and where they and auditors read them. */
@RestController
public class WorkflowDraftController {

    private final CommandBus commands;
    private final QueryBus queries;

    public WorkflowDraftController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @GetMapping("/workflow-drafts")
    public DraftsResponse all() {
        DomainQueryResponse<List<WorkflowDraft>> response = queries.push(new FindWorkflowDraftsQuery());
        return new DraftsResponse(response.getResponse().stream().map(DraftSummary::of).toList());
    }

    @GetMapping("/workflow-drafts/{name}")
    public DraftResponse get(@PathVariable String name) {
        DomainQueryResponse<WorkflowDraftDetails> response = queries.push(new FindWorkflowDraftQuery(name));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no draft of a workflow '%s'".formatted(name));
        }
        return DraftResponse.of(response.getResponse());
    }

    @PutMapping("/workflow-drafts/{name}")
    public RevisionResponse save(
            @PathVariable String name, @RequestBody DraftRequest request, Principal caller) {
        var response = commands.push(new SaveWorkflowDraftCommand(
                name,
                ref(request.base()),
                request.title(),
                request.use(),
                content(request),
                new LinkedHashSet<>(request.projects() == null ? List.<String>of() : present(request.projects())),
                revision(request.revision()),
                caller.getName()));
        if (!response.isSuccess()) {
            throw status((WorkflowRefusal) response.getResponse());
        }
        return new RevisionResponse((Integer) response.getResponse());
    }

    /** Also succeeds if there is none. */
    @DeleteMapping("/workflow-drafts/{name}")
    public ResponseEntity<Void> delete(@PathVariable String name) {
        commands.push(new DeleteWorkflowDraftCommand(name));
        return ResponseEntity.noContent().build();
    }

    /** Computed for the draft as it is stored; nothing is kept of it. */
    @GetMapping("/workflow-drafts/{name}/check")
    public CheckResponse check(@PathVariable String name) {
        DomainQueryResponse<DraftCheckResult> response = queries.push(new CheckWorkflowDraftQuery(name));
        var result = response.getResponse();
        if (result.refusal() != null) {
            throw status(result.refusal());
        }
        return CheckResponse.of(result.check());
    }

    static ResponseStatusException status(WorkflowRefusal refusal) {
        var status = switch (refusal.reason()) {
            case INVALID -> HttpStatus.BAD_REQUEST;
            case OUTDATED, FILE -> HttpStatus.CONFLICT;
            case UNKNOWN -> HttpStatus.NOT_FOUND;
            case NEEDS_SECURITY -> HttpStatus.FORBIDDEN;
            case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        return new ResponseStatusException(status, refusal.message());
    }

    private static ResponseStatusException unreadable(String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, why);
    }

    static int revision(Integer revision) {
        if (revision == null) {
            throw unreadable("'revision' is required: that of the draft that was read, or 0 for a new one");
        }
        return revision;
    }

    static WorkflowRef ref(String text) {
        var parts = text == null ? new String[0] : text.split("@", -1);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            throw unreadable("'base' must be a workflow version, such as simple@2.0.0");
        }
        return new WorkflowRef(parts[0], parts[1]);
    }

    private static <T> List<T> present(List<T> values) {
        if (values.stream().anyMatch(Objects::isNull)) {
            throw unreadable("A list cannot hold null");
        }
        return values;
    }

    private static DraftContent content(DraftRequest request) {
        if (request.stages() == null) {
            throw unreadable("'stages' is required, and can be empty");
        }
        var iterations = request.iterations();
        return new DraftContent(
                present(request.stages()).stream().map(StageRequest::stage).toList(),
                request.feedbackTo(),
                iterations == null
                        ? null
                        : new IterationRules(
                                iterations.required(),
                                iterations.scopeApprovers() == null
                                        ? List.of()
                                        : present(iterations.scopeApprovers()),
                                iterations.changeApprovers() == null
                                        ? List.of()
                                        : present(iterations.changeApprovers()),
                                Boolean.TRUE.equals(iterations.signature())),
                request.release() == null ? null : request.release().rules());
    }

    /** {@code revision} is that which was read, 0 for a new draft. Everything of a stage may be left out. */
    public record DraftRequest(
            String base,
            String title,
            String use,
            List<StageRequest> stages,
            String feedbackTo,
            IterationsRequest iterations,
            ReleaseRequest release,
            List<String> projects,
            Integer revision) {}

    public record ReleaseRequest(List<String> approvers, Boolean signature, Boolean auditPack) {

        ReleaseRules rules() {
            return new ReleaseRules(
                    approvers == null ? List.of() : present(approvers),
                    Boolean.TRUE.equals(signature),
                    Boolean.TRUE.equals(auditPack));
        }

        static ReleaseRequest of(ReleaseRules rules) {
            return rules == null ? null : new ReleaseRequest(rules.approvers(), rules.signature(), rules.auditPack());
        }
    }

    public record IterationsRequest(
            boolean required, List<String> scopeApprovers, List<String> changeApprovers, Boolean signature) {}

    public record StageRequest(
            String id, String agent, ReworkRequest rework, GateRequest gate, ExitRequest exit, Integer maxParallel) {

        Stage stage() {
            return new Stage(
                    id,
                    agent,
                    rework == null ? null : new Rework(rework.stage(), rework.maxRounds()),
                    gate == null ? null : gate.gate(),
                    exit == null
                            ? null
                            : new Exit(
                                    exit.checks() == null ? List.of() : present(exit.checks()),
                                    exit.failOn(),
                                    exit.minCoverage()),
                    maxParallel == null ? null : new Tasks(maxParallel));
        }

        static StageRequest of(Stage stage) {
            var rework = stage.rework();
            var gate = stage.gate();
            var exit = stage.exit();
            return new StageRequest(
                    stage.id(),
                    stage.agentRole(),
                    rework == null ? null : new ReworkRequest(rework.stage(), rework.maxRounds()),
                    gate == null
                            ? null
                            : new GateRequest(
                                    gate.returnTo(), ProjectController.levels(gate.approvers()), gate.signature()),
                    exit == null ? null : new ExitRequest(exit.checks(), exit.failOn(), exit.minCoverage()),
                    stage.tasks() == null ? null : stage.tasks().maxParallel());
        }
    }

    public record ReworkRequest(String stage, int maxRounds) {}

    /** {@code approvers} has the lowest tier of each role. */
    public record GateRequest(String returnTo, Map<String, Integer> approvers, Boolean signature) {

        Gate gate() {
            var tiers = new LinkedHashMap<String, RiskTier>();
            if (approvers != null) {
                approvers.forEach((role, level) -> {
                    if (role == null || level == null
                            || level < RiskTier.LOWEST.level()
                            || level > RiskTier.HIGHEST.level()) {
                        throw unreadable("The approver role '%s' needs a tier from 0 to 3".formatted(role));
                    }
                    tiers.put(role, new RiskTier(level));
                });
            }
            return new Gate(returnTo, tiers, Boolean.TRUE.equals(signature));
        }
    }

    public record ExitRequest(List<String> checks, String failOn, Integer minCoverage) {}

    public record RevisionResponse(int revision) {}

    public record DraftsResponse(List<DraftSummary> drafts) {}

    public record DraftSummary(String name, String base, String title, String changedBy, Instant changedAt) {

        static DraftSummary of(WorkflowDraft draft) {
            return new DraftSummary(
                    draft.name(), draft.base().toString(), draft.title(), draft.changedBy(), draft.changedAt());
        }
    }

    /** {@code text} is null while the entries are not yet a definition. */
    public record DraftResponse(
            String name,
            String base,
            String title,
            String use,
            List<StageRequest> stages,
            String feedbackTo,
            IterationsRequest iterations,
            ReleaseRequest release,
            List<String> projects,
            int revision,
            String changedBy,
            Instant changedAt,
            String text,
            ChoicesResponse choices) {

        static DraftResponse of(WorkflowDraftDetails details) {
            var draft = details.draft();
            var content = draft.content();
            var iterations = content.iterations();
            return new DraftResponse(
                    draft.name(),
                    draft.base().toString(),
                    draft.title(),
                    draft.use(),
                    content.stages().stream().map(StageRequest::of).toList(),
                    content.feedbackTo(),
                    iterations == null
                            ? null
                            : new IterationsRequest(
                                    iterations.required(),
                                    iterations.scopeApprovers(),
                                    iterations.changeApprovers(),
                                    iterations.signature()),
                    ReleaseRequest.of(content.release()),
                    List.copyOf(draft.projects()),
                    draft.revision(),
                    draft.changedBy(),
                    draft.changedAt(),
                    details.text(),
                    ChoicesResponse.of(details.choices()));
        }
    }

    public record AgentChoice(String role, boolean keepsChanges, boolean specifies, boolean plans) {}

    public record ProjectChoiceResponse(String key, String name, String workflow) {}

    public record ChoicesResponse(
            List<AgentChoice> agents,
            List<String> checks,
            List<String> severities,
            List<String> approverRoles,
            List<ProjectChoiceResponse> projects) {

        static ChoicesResponse of(WorkflowDraftDetails.Choices choices) {
            Set<String> keeping = choices.keeping();
            return new ChoicesResponse(
                    choices.agents().stream()
                            .map(role -> new AgentChoice(
                                    role,
                                    keeping.contains(role),
                                    choices.specifying().contains(role),
                                    choices.planning().contains(role)))
                            .toList(),
                    choices.checks(),
                    choices.severities(),
                    choices.approverRoles(),
                    choices.projects().stream()
                            .map(project -> new ProjectChoiceResponse(
                                    project.key(), project.name(), project.workflow()))
                            .toList());
        }
    }

    /**
     * {@code version} is that which publishing would add; {@code problem} is null if the draft is a valid one, and names
     * the stage that it concerns in {@code stage}.
     */
    public record CheckResponse(
            String version,
            boolean publishable,
            ProblemResponse problem,
            List<DemandResponse> demands,
            List<ViolationResponse> violations,
            List<ChangeResponse> changes,
            List<String> lessControl,
            List<ClassResponse> unfit,
            List<ProjectResponse> projects,
            List<AskedResponse> asked,
            int mostRuns,
            RecentResponse recent) {

        static CheckResponse of(DraftCheck check) {
            return new CheckResponse(
                    check.ref().toString(),
                    check.publishable(),
                    check.problem() == null
                            ? null
                            : new ProblemResponse(check.problem().stage(), check.problem().message()),
                    check.demands().stream()
                            .map(demand -> new DemandResponse(
                                    demand.kind().name(),
                                    demand.item(),
                                    demand.tier() == null ? null : demand.tier().level(),
                                    demand.sources()))
                            .toList(),
                    check.violations().stream()
                            .map(violation -> new ViolationResponse(
                                    violation.way().kind().name(),
                                    violation.way().missing(),
                                    violation.way().changedBy(),
                                    violation.way().way(),
                                    violation.message()))
                            .toList(),
                    check.difference().changes().stream()
                            .map(change -> new ChangeResponse(change.setting(), change.from(), change.to()))
                            .toList(),
                    check.difference().lessControl(),
                    check.unfit().stream()
                            .map(fit -> new ClassResponse(fit.name(), fit.reasons()))
                            .toList(),
                    check.projects().stream()
                            .map(fit -> new ProjectResponse(
                                    fit.key(), fit.name(), fit.workflow(), fit.waits(), fit.problems(),
                                    fit.warnings()))
                            .toList(),
                    check.asked().stream()
                            .map(asked -> new AskedResponse(
                                    asked.tier().level(), asked.stage(), asked.byDefinition(), asked.byDemands()))
                            .toList(),
                    check.mostRuns(),
                    RecentResponse.of(check.recent()));
        }
    }

    /**
     * What the draft would have meant for work that ended, computed from what was recorded; no agent ran.
     * {@code estimate} is null without work.
     */
    public record RecentResponse(
            int sample,
            int withoutAssessment,
            List<ScrutinyResponse> scrutiny,
            List<String> checksAdded,
            List<String> checksRemoved,
            List<BlockedResponse> blocked,
            EstimateResponse estimate) {

        static RecentResponse of(RecentComparison recent) {
            if (recent == null) {
                return null;
            }
            var estimate = recent.estimate();
            return new RecentResponse(
                    recent.sample(),
                    recent.withoutAssessment(),
                    recent.scrutiny().stream()
                            .map(found -> new ScrutinyResponse(
                                    found.workItemId().value().toString(), found.before(), found.after(),
                                    found.less()))
                            .toList(),
                    recent.checksAdded(),
                    recent.checksRemoved(),
                    recent.blocked().stream()
                            .map(found -> new BlockedResponse(
                                    found.workItemId().value().toString(), found.rounds(), found.allowed()))
                            .toList(),
                    estimate == null
                            ? null
                            : new EstimateResponse(
                                    estimate.baseUsd(), estimate.draftUsd(), estimate.lowerBound(),
                                    estimate.rolesWithoutWork(), estimate.unpriced()));
        }
    }

    public record ScrutinyResponse(String workItem, List<String> before, List<String> after, boolean less) {}

    public record BlockedResponse(String workItem, int rounds, int allowed) {}

    public record EstimateResponse(
            BigDecimal baseUsd,
            BigDecimal draftUsd,
            boolean lowerBound,
            List<String> rolesWithoutWork,
            boolean unpriced) {}

    public record ProblemResponse(String stage, String message) {}

    public record DemandResponse(String kind, String item, Integer tier, List<String> sources) {}

    public record ViolationResponse(
            String kind, String missing, String changedBy, List<String> way, String message) {}

    public record ChangeResponse(String setting, String from, String to) {}

    public record ClassResponse(String name, List<String> reasons) {}

    public record ProjectResponse(
            String key, String name, String workflow, boolean waits, List<String> problems, List<String> warnings) {}

    public record AskedResponse(int tier, String stage, List<String> byDefinition, List<String> byDemands) {}
}
